"""Desenha a marca da Molda: um m cujas pernas param onde o círculo (a arte) começa.
Gera os ícones do Android (celular e relógio) e marca.svg. uso: python3 icone.py"""
from math import hypot, sqrt
from pathlib import Path
AQUI = Path(__file__).parent
E = 0.86                     # tamanho da marca dentro do ícone
q = lambda v: 54 + (v - 54) * E
T, VAO = 10.5 * E, 4.2 * E   # traço das pernas e folga até a arte
X = tuple(map(q, (35.4, 54.9, 74.4)))  # o centro de cada perna
TOPO, CX, CY, R = q(33.6), q(68.6), q(70.2), 14.2 * E
r = (X[1] - X[0]) / 2
y = TOPO + r                 # onde o arco vira perna
para = [q(76.6)] + [CY - sqrt((R + VAO + T / 2) ** 2 - (x - CX) ** 2) for x in X[1:]]
f = lambda v: f"{v:.2f}".rstrip("0").rstrip(".")
M = (f"M{f(X[0])},{f(para[0])}V{f(y)}A{f(r)},{f(r)} 0,0 1,{f(X[1])} {f(y)}V{f(para[1])}"
     f"M{f(X[1])},{f(y)}A{f(r)},{f(r)} 0,0 1,{f(X[2])} {f(y)}V{f(para[2])}")
ARTE = f"M{f(CX)},{f(CY - R)}a{f(R)},{f(R)} 0,1 0,0.01 0z"
CREME, NOITE, NOITE2, CORAL, ROSA = "#FFF4E4", "#232A45", "#0B0D14", "#FFA45C", "#F2456B"
for px, py in ((X[0], para[0]), (CX, CY)):  # tudo dentro da área que nenhum formato de ícone corta
    assert hypot(px - 54, py - 54) + (R if px == CX else T / 2) < 33, (px, py)

(AQUI / "marca.svg").write_text(f'''<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 108 108"><defs>
<radialGradient id="n" cx=".35" cy=".2" r="1"><stop offset="0" stop-color="{NOITE}"/><stop offset="1" stop-color="{NOITE2}"/></radialGradient>
<linearGradient id="a" x1=".2" y1="0" x2=".8" y2="1"><stop offset="0" stop-color="{CORAL}"/><stop offset="1" stop-color="{ROSA}"/></linearGradient></defs>
<rect id="fundo" width="108" height="108" fill="url(#n)"/><path id="m" d="{M}" fill="none" stroke="{CREME}" stroke-width="{f(T)}" stroke-linecap="round"/>
<circle id="arte" cx="{CX}" cy="{CY}" r="{R}" fill="url(#a)"/></svg>''')

VD = '''<vector xmlns:android="http://schemas.android.com/apk/res/android" xmlns:aapt="http://schemas.android.com/aapt"
    android:width="108dp" android:height="108dp" android:viewportWidth="108" android:viewportHeight="108">
{}</vector>
'''
fundo = f'''    <path android:pathData="M0,0h108v108h-108z"><aapt:attr name="android:fillColor">
        <gradient android:type="radial" android:centerX="38" android:centerY="22" android:gradientRadius="108"
            android:startColor="{NOITE}" android:endColor="{NOITE2}" />
    </aapt:attr></path>
'''
def frente(m, arte):
    return (f'    <path android:strokeColor="{m}" android:strokeWidth="{f(T)}" android:strokeLineCap="round"\n        android:pathData="{M}" />\n'
            f'    <path {arte} android:pathData="{ARTE}"' )
grad = f'''><aapt:attr name="android:fillColor">
        <gradient android:startX="{f(CX - R * .6)}" android:startY="{f(CY - R)}" android:endX="{f(CX + R * .6)}" android:endY="{f(CY + R)}"
            android:startColor="{CORAL}" android:endColor="{ROSA}" />
    </aapt:attr></path>
'''
adaptivo = '''<adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">
    <background android:drawable="@drawable/icone_fundo" />
    <foreground android:drawable="@drawable/icone_frente" />
    <monochrome android:drawable="@drawable/icone_mono" />
</adaptive-icon>
'''
for app in ("celular", "relogio"):
    res = AQUI.parent / app / "src/main/res"
    (res / "mipmap-anydpi").mkdir(parents=True, exist_ok=True)
    (res / "drawable/icone_fundo.xml").write_text(VD.format(fundo))
    (res / "drawable/icone_frente.xml").write_text(VD.format(frente(CREME, "") + grad))
    (res / "drawable/icone_mono.xml").write_text(VD.format(frente("#FFFFFF", 'android:fillColor="#FFFFFF"') + " />\n"))
    (res / "mipmap-anydpi/icone.xml").write_text(adaptivo)
