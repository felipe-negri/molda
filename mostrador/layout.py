import math
from functools import lru_cache

import numpy as np
from PIL import Image, ImageDraw, ImageFilter

from .digitos import distinguivel, pior_visivel
from .imagem import N
from .indicadores import RAIO_REDONDO, redondos

MIN_VISIVEL = 0.65
MIN_DISTINTO = 0.6  # parte do que diferencia um número do outro que fica à mostra
RAIO, TOPO, BASE_Y = 208, 88, 390  # área livre dos arcos e dos blocos
MAX_H = 290
FOLGA = 8  # distância entre o número e o assunto
VAO, VAO_PONTOS = 8, 26  # entre dígitos; entre a hora e os minutos
LARGURAS = (110, 98, 88, 80, 74, 68, 62, 56, 50)
ESTREITAS = (44, 38)  # só quando há indicadores redondos ao lado da hora
PADRAO = 1.7  # altura / largura do número sem esticar
DESIGUAL = 2.6  # quantas vezes o maior pode ser mais alto que o menor


def _min_h(w):
    return int(1.45 * w)


@lru_cache(maxsize=None)
def _circulo(x, w):
    """Faixa vertical em que um dígito de x a x+w cabe na área livre."""
    d = max(abs(x - 240), abs(x + w - 240))
    meia = math.isqrt(RAIO ** 2 - d ** 2) if d < RAIO else 0
    return max(TOPO, 240 - meia), min(BASE_Y, 240 + meia)


def _afastado(frente):
    """O assunto sem riscos finos e engordado pela folga, um ponto a cada 2."""
    m = Image.fromarray((frente * 255).astype(np.uint8)).resize((N // 2, N // 2), Image.NEAREST)
    m = m.filter(ImageFilter.BoxBlur(2)).point(lambda v: 255 if v == 255 else 0)
    return np.asarray(m.filter(ImageFilter.BoxBlur(2 + FOLGA // 2))) > 0


def _livre(ocupado, w):
    """Para cada (y, x), de 2 em 2: quanto um dígito de largura w desce dali sem encostar em nada."""
    soma = np.pad(np.cumsum(ocupado, axis=1, dtype=np.int16), ((0, 0), (1, 0)))
    toca = soma[:, w // 2:] > soma[:, :-(w // 2)]
    ys = np.arange(0, N, 2, dtype=np.int16)[:, None]
    fim = np.minimum.accumulate(np.where(toca, ys, N)[::-1])[::-1]
    alto, baixo = np.array([_circulo(x, w) for x in range(0, N - w + 1, 2)]).T
    return np.where(ys < alto, 0, np.maximum(np.minimum(fim, baixo) - ys, 0))


def _alturas(hs, w):
    """Múltiplas de 4 e sem um número gigante ao lado de um pequeno; 0 onde algum não cabe."""
    menor = hs.min(axis=-1, keepdims=True)
    hs = np.minimum(np.minimum(hs, MAX_H), (menor * DESIGUAL).astype(int)) // 4 * 4
    return np.where(menor < _min_h(w), 0, hs)


def _tamanho(hs, w):
    """Área da hora; o menor número pesa mais, porque é ele que se perde de longe."""
    maior = np.maximum(hs.max(axis=-1), 1)
    return w * hs.sum(axis=-1) * (hs.min(axis=-1) / maior) ** 0.3


def _solto(frente, larguras):
    """Hora inteira à mostra: cada número desce sozinho até quase tocar o assunto. (nota, dígitos, dois pontos)"""
    ocupado = _afastado(frente)
    melhor = (0, None, None)
    livre_pontos = _livre(ocupado, 14)
    for w in larguras:
        livre = _livre(ocupado, w)
        if w <= 80:
            largo = 4 * w + 2 * VAO + VAO_PONTOS
            ys = np.arange(TOPO, 270, 6)
            x0 = 240 - largo // 2 + np.arange(-60, 61, 12)
            x0 = x0[(x0 >= 0) & (x0 + largo <= N)] // 2 * 2
            passos = np.array([0, w + VAO, 2 * w + VAO + VAO_PONTOS, 3 * w + 2 * VAO + VAO_PONTOS])
            hs = _alturas(livre[ys // 2][:, (x0[:, None] + passos) // 2], w)
            meio = x0 + passos[2] - VAO_PONTOS // 2
            hp = np.minimum(livre_pontos[ys // 2][:, (meio - 7) // 2], hs[..., 1:3].min(axis=-1))
            notas = np.where(hp >= 50, _tamanho(hs, w), 0)
            i, j = np.unravel_index(notas.argmax(), notas.shape)
            if notas[i, j] > melhor[0]:
                melhor = (float(notas[i, j]), [[int(x0[j] + p), int(ys[i]), w, int(h)] for p, h in zip(passos, hs[i, j])],
                          [int(meio[j]), int(ys[i]), int(hp[i, j])])
        # assunto de lado: horas em cima dos minutos, cada coluna até onde der
        ys, xs = np.arange(TOPO, 200, 8), np.arange(32, 448 - 2 * w - VAO, 8)
        coluna = livre[ys // 2][:, (xs[:, None] + np.array([0, w + VAO])) // 2]
        hs = _alturas((coluna - VAO) // 2, w)
        notas = 2 * _tamanho(hs, w)
        i, j = np.unravel_index(notas.argmax(), notas.shape)
        if notas[i, j] > melhor[0]:
            melhor = (float(notas[i, j]), [[int(xs[j] + (n % 2) * (w + VAO)), int(ys[i] + (n // 2) * (hs[i, j, n % 2] + VAO)),
                                            w, int(hs[i, j, n % 2])] for n in range(4)], None)
    return melhor


def _bate(rects, discos):
    """Algum número encosta num indicador redondo?"""
    return any(math.hypot(cx - min(max(cx, x), x + w), cy - min(max(cy, y), y + h)) < RAIO_REDONDO + FOLGA
               for x, y, w, h in rects for cx, cy in discos)


def _por_tras(frente, larguras, discos):
    """O assunto toma a tela: uma linha no alto, com ele passando na frente da parte de baixo dos números."""
    for y in range(TOPO, 250, 12):
        for w in larguras[2:]:
            x0 = 240 - (4 * w + 2 * VAO + VAO_PONTOS) // 2
            xs = [x0, x0 + w + VAO, x0 + 2 * w + VAO + VAO_PONTOS, x0 + 3 * w + 2 * VAO + VAO_PONTOS]
            hs = []
            for x in xs:
                alto, baixo = _circulo(x, w)
                cobre = frente[y:, x:x + w].mean(axis=1) > 0.35
                toque = int(np.argmax(cobre) * 1.2) if cobre.any() else N
                hs.append(min(max(toque, _min_h(w), 116), baixo - y) if y >= alto else 0)
            hs = _alturas(np.array(hs), w)
            digs = [[x, y, w, h] for x, h in zip(xs, hs.tolist())]
            if hs.any() and not _bate(digs, discos):
                yield digs, [xs[2] - VAO_PONTOS // 2, y, min(digs[1][3], digs[2][3])]


def _legiveis(frente, digs):
    """Fração visível de cada dígito, ou None se algum deles deixa de ser lido."""
    vis = []
    for i, r in enumerate(digs):
        v = pior_visivel(frente, r, i)[0]
        if v < MIN_VISIVEL or distinguivel(frente, r, i) < MIN_DISTINTO:
            return None
        vis.append(v)
    return vis


def escolher(frente, discos=()):
    achado = avaliar(frente, discos=discos)
    return achado and achado[1:]


def avaliar(frente, tampada=True, discos=()):
    """Melhor lugar para a hora: (nota, dígitos, dois pontos), ou None se o assunto cobre demais.
    Só com tampada=True aceita o assunto por cima dos números, e só se não houver lugar livre.
    discos: centros dos indicadores redondos em uso, de que a hora sempre desvia."""
    larguras, ocupado = LARGURAS, frente
    if discos:
        m = Image.fromarray(frente)
        for x, y in discos:
            ImageDraw.Draw(m).ellipse((x - RAIO_REDONDO, y - RAIO_REDONDO, x + RAIO_REDONDO, y + RAIO_REDONDO), fill=1)
        larguras, ocupado = LARGURAS + ESTREITAS, np.array(m)
    solto = _solto(ocupado, larguras)
    if solto[0]:
        return solto
    if not tampada:
        return None
    melhor = None
    opcoes = [(float(_tamanho(np.array([r[3] for r in d]), d[0][2])) / 2, d, p) for d, p in _por_tras(frente, larguras, discos)]
    for nota, digs, pontos in sorted(opcoes, key=lambda c: -c[0]):  # vale metade: hora tampada lê pior
        if melhor and nota <= melhor[0]:
            break  # nenhum dos que faltam alcança o melhor
        vis = _legiveis(frente, digs)
        if vis and nota * sum(vis) / 4 > (melhor[0] if melhor else 0):
            melhor = (nota * sum(vis) / 4, digs, pontos)
    return melhor


def _padrao(digs, pontos):
    """Os quatro números iguais, na proporção normal, sem passar de onde o menor deles já cabia."""
    w = digs[0][2]
    h = min(min(r[3] for r in digs), round(PADRAO * w))
    alto = digs[0][1]
    return ([[x, alto if pontos or i < 2 else alto + h + VAO, w, h] for i, (x, _, _, _) in enumerate(digs)],
            pontos and [pontos[0], alto, h])


def _meio(digs):
    return (digs[0][0] + digs[3][0] + digs[3][2]) / 2


def redimensionar(digs, pontos, escala, encurta=True):
    """Aumenta ou diminui a hora em torno do próprio centro. Ao crescer ela anda, e encurta se puder, para
    não sair da área livre; passar por trás do assunto é escolha de quem aumentou."""
    cx = _meio(digs)
    cy = (min(y for _, y, _, _ in digs) + max(y + h for _, y, _, h in digs)) / 2
    anda = [(dx, dy) for dy in range(-120, 121, 6) for dx in range(-48, 49, 8)] if escala > 1 else [(0, 0)]
    while abs(escala - 1) > 0.01:
        w = round(digs[0][2] * escala)
        melhor = None
        for dx, dy in anda:
            novos = []
            for x, y, _, h in digs:
                x, y, h = round(cx + dx + (x - cx) * escala), round(cy + dy + (y - cy) * escala), round(h * escala)
                if escala > 1:  # ao diminuir em torno do centro, continua dentro
                    alto, baixo = _circulo(x, w)
                    menor = min(_min_h(w), MAX_H) if encurta else h
                    h = min(h, baixo - y)
                    if y < alto or h < menor:
                        break
                novos.append([x, y, w, h])
            else:
                nota = sum(r[3] for r in novos) - abs(dx) - abs(dy) / 2
                if not melhor or nota > melhor[0]:
                    melhor = nota, novos, dx
        if melhor:
            _, novos, dx = melhor
            return novos, pontos and [round(cx + dx + (pontos[0] - cx) * escala), novos[0][1],
                                      min(round(pontos[2] * escala), novos[1][3], novos[2][3])]
        escala -= 0.02  # não cabe deste tamanho: o maior que couber
    return digs, pontos


def no_lugar(frente, digs, pontos, escala, lugar, molda):
    """A hora onde o usuário a pôs: lugar = (centro x, topo). Se sairia da área livre, volta em direção ao meio.
    Com molda, cada número ainda desce até quase tocar o assunto."""
    centro, teto = _meio(digs), max(r[3] for r in digs)
    iguais, _ = _padrao(digs, pontos)
    while True:
        w, h, vao = round(digs[0][2] * escala), round(iguais[0][3] * escala), round(VAO * escala)
        altura = h if pontos else 2 * h + vao
        for k in np.linspace(0, 1, 41):
            cx = lugar[0] + (240 - lugar[0]) * k
            y = round((lugar[1] + (239 - altura / 2 - lugar[1]) * k) / 2) * 2
            xs = [round((cx + (x - centro) * escala) / 2) * 2 for x, _, _, _ in digs]
            ys = [y if pontos or i < 2 else y + h + vao for i in range(4)]
            limites = [_circulo(x, w) for x in xs]
            if all(alto <= b and b + h <= baixo for b, (alto, baixo) in zip(ys, limites)):
                break
        else:
            escala -= 0.02
            continue
        break
    hs = [h] * 4
    if molda:
        livre = _livre(_afastado(frente), w + w % 2)[y // 2][np.array(xs) // 2]
        livre = np.minimum(livre if pontos else (livre[:2] - vao) // 2, round(teto * escala))
        livre = _alturas(livre, w)
        if livre.any():  # senão está em cima do assunto: fica com os números iguais
            hs = [int(v) for v in (livre if pontos else [*livre, *livre])]
            ys = [y if pontos or i < 2 else y + hs[i] + vao for i in range(4)]
    novos = [[x, b, w, a] for x, b, a in zip(xs, ys, hs)]
    return novos, pontos and [round(cx + (pontos[0] - centro) * escala), y, min(hs[1:3])]


def posicionar(cfg, mascara):
    """Preenche os dígitos no cfg. Se o assunto cobre demais, a hora passa para a frente (máscara vazia)."""
    discos = redondos(cfg.get("lugares") or {})
    achado = escolher(np.array(mascara) > 127, discos)
    na_frente = not achado
    if na_frente:
        cfg["recorte"], mascara = "nenhum", mascara.point(lambda _: 0)
        achado = escolher(np.array(mascara) > 127, discos)
    escala, lugar, molda = cfg.get("tamanho") or 1, cfg.get("hora"), cfg.get("formato") != "padrao"
    frente = np.array(mascara) > 127
    if lugar:
        digs, pontos = no_lugar(frente, *achado, escala, lugar, molda)
    else:
        digs, pontos = redimensionar(*(achado if molda else _padrao(*achado)), escala, molda)
    cfg["digitos"], cfg["dois_pontos"] = digs, pontos
    cfg["lugar"] = [_meio(digs), digs[0][1], digs[0][2] / achado[0][0][2]]  # onde ficou de fato, para o app
    if (escala > 1 or lugar) and not na_frente and not _legiveis(frente, digs):
        na_frente, cfg["recorte"], mascara = True, "nenhum", mascara.point(lambda _: 0)
    return mascara, na_frente
