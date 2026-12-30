"""Gera o APK molde que o celular usa: os mesmos nomes de arquivo que o motor produz, com conteúdo qualquer."""
import shutil
import subprocess
import sys
from pathlib import Path

RAIZ = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(RAIZ))
from PIL import Image  # noqa: E402

from mostrador import app, recursos  # noqa: E402

CFG = {"nome": "foto", "rotulo": "Molda", "cor_hora": "#96ebe8", "cor_contorno": "#101014", "tema": "escuro",
       "lugares": {}, "digitos": [[91, 96, 66, 150], [162, 96, 66, 150], [252, 96, 66, 150], [323, 96, 66, 150]],
       "dois_pontos": [240, 96]}

res = RAIZ / "android/app/src/main/res"
shutil.rmtree(res, ignore_errors=True)
ARTE = (CFG, Image.new("RGB", (480, 480), (16, 16, 24)), Image.new("L", (480, 480)))
recursos.gerar(*ARTE, res, [ARTE] * (app.MAXIMO - 1))  # lugar para as artes que se revezam
subprocess.run(["./gradlew", "-q", "clean", "assembleDebug", "-Parte=foto", "-Pmodelo=1"], cwd=RAIZ / "android",
               check=True)
apk = RAIZ / "android/app/build/outputs/apk/debug/app-debug.apk"
for destino in (RAIZ / "build/molde.apk", RAIZ / "app/celular/src/main/assets/molde.apk"):
    destino.parent.mkdir(parents=True, exist_ok=True)
    shutil.copy(apk, destino)
    print(destino)
