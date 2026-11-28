"""Calcula la similitud coseno entre preguntas de prueba y los fragmentos del corpus con Azure OpenAI.

Uso: AZURE_OPENAI_API_KEY=... AZURE_OPENAI_ENDPOINT=https://... python docs/scripts/calibrar_rag.py
"""
import json
import math
import os
import pathlib
import urllib.request

ENDPOINT = os.environ["AZURE_OPENAI_ENDPOINT"].rstrip("/")
KEY = os.environ["AZURE_OPENAI_API_KEY"]
DEPLOYMENT = os.environ.get("AZURE_OPENAI_EMBEDDING_DEPLOYMENT", "text-embedding-3-small")
CORPUS = pathlib.Path(__file__).resolve().parents[2] / "asistente-service/src/main/resources/protocolos/corpus.json"

PREGUNTAS = [
    "¿Cuáles son las medidas iniciales ante una crisis hipertensiva?",
    "¿Cuándo se administra el primer antibiótico en sepsis?",
    "¿Cuál es el tratamiento de primera línea para la diabetes tipo 2?",
    "¿Qué está contraindicado en una crisis hipertensiva?",
    "¿Cómo rehidrato a un niño con deshidratación moderada?",
    "¿Cuál es la dosis de adrenalina en anafilaxia?",
    "¿Cómo se trata una fractura de cadera?",
    "Hola, ¿qué tal?",
]


def embeddings(textos):
    req = urllib.request.Request(
        f"{ENDPOINT}/openai/deployments/{DEPLOYMENT}/embeddings?api-version=2024-10-21",
        data=json.dumps({"input": textos}, ensure_ascii=False).encode("utf-8"),
        headers={"api-key": KEY, "Content-Type": "application/json"},
    )
    with urllib.request.urlopen(req, timeout=90) as r:
        return [d["embedding"] for d in json.load(r)["data"]]


def coseno(a, b):
    return sum(x * y for x, y in zip(a, b)) / (math.sqrt(sum(x * x for x in a)) * math.sqrt(sum(y * y for y in b)))


def main():
    corpus = json.loads(CORPUS.read_text(encoding="utf-8"))
    fragmentos = [
        (p["id"], s["nombre"], f'{p["id"]} — {p["titulo"]}\n{s["nombre"]}: {s["contenido"]}')
        for p in corpus["protocolos"] for s in p["secciones"]
    ]
    vectores = embeddings([f[2] for f in fragmentos] + PREGUNTAS)
    vf, vq = vectores[: len(fragmentos)], vectores[len(fragmentos):]
    for pregunta, v in zip(PREGUNTAS, vq):
        mejores = sorted(((coseno(v, f), p, s) for (p, s, _), f in zip(fragmentos, vf)), reverse=True)[:3]
        print(pregunta[:60].ljust(62), " | ".join(f"{sim:.2f} {p} {s[:14]}" for sim, p, s in mejores))


if __name__ == "__main__":
    main()
