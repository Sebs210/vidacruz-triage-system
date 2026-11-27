package com.vidacruz.asistente.application.service;

import com.vidacruz.asistente.application.port.in.IndexarCorpusUseCase;
import com.vidacruz.asistente.application.port.out.CorpusProtocolos;
import com.vidacruz.asistente.application.port.out.ProveedorEmbeddings;
import com.vidacruz.asistente.application.port.out.RepositorioFragmentos;
import com.vidacruz.asistente.domain.model.Fragmento;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.reactive.TransactionalOperator;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.util.List;

/** Indexación idempotente del corpus: solo reembebe cuando cambia el checksum del archivo de protocolos. */
@Service
public class IndexadorCorpusService implements IndexarCorpusUseCase {

    private static final Logger log = LoggerFactory.getLogger(IndexadorCorpusService.class);

    private final CorpusProtocolos corpus;
    private final ProveedorEmbeddings embeddings;
    private final RepositorioFragmentos repositorio;
    private final TransactionalOperator tx;

    public IndexadorCorpusService(CorpusProtocolos corpus, ProveedorEmbeddings embeddings,
                                  RepositorioFragmentos repositorio, TransactionalOperator tx) {
        this.corpus = corpus;
        this.embeddings = embeddings;
        this.repositorio = repositorio;
        this.tx = tx;
    }

    @Override
    public Mono<Integer> indexarSiHaceFalta() {
        String checksum = corpus.checksum();
        return repositorio.versionIndexada().defaultIfEmpty("")
                .zipWith(repositorio.contar())
                .flatMap(t -> {
                    boolean alDia = checksum.equals(t.getT1()) && t.getT2() > 0;
                    if (alDia) {
                        log.info("Corpus ya indexado (checksum {}, {} fragmentos)", checksum.substring(0, 12), t.getT2());
                        return Mono.just(0);
                    }
                    return reindexar(checksum);
                });
    }

    private Mono<Integer> reindexar(String checksum) {
        List<Fragmento> fragmentos = corpus.fragmentos();
        log.info("Indexando corpus: {} fragmentos de {} protocolos", fragmentos.size(),
                fragmentos.stream().map(Fragmento::protocolo).distinct().count());
        return embeddings.embedTodos(fragmentos.stream().map(Fragmento::textoParaEmbedding).toList())
                .flatMap(vectores -> {
                    Mono<Integer> escritura = repositorio.reemplazarTodo()
                            .thenMany(Flux.range(0, fragmentos.size())
                                    .concatMap(i -> repositorio.guardar(fragmentos.get(i), vectores.get(i))))
                            .then(repositorio.registrarVersion(checksum))
                            .thenReturn(fragmentos.size());
                    return tx.transactional(escritura);
                })
                .doOnSuccess(n -> log.info("Corpus indexado: {} fragmentos", n));
    }
}
