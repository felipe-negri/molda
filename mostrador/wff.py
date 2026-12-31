import zlib
import xml.etree.ElementTree as ET

from . import indicadores as ind
from .digitos import POSSIVEIS, area_pontos

TEMAS = {
    "claro": {"tarja": "#CDD0D0D8", "texto": "#16161C", "suave": "#373741"},
    "escuro": {"tarja": "#AA08080A", "texto": "#FFFFFF", "suave": "#CDCDD7"},
}
HORA = "([IS_24_HOUR_MODE] ? [HOUR_0_23] : [HOUR_1_12])"
FONTES_DIGITO = (f"floor({HORA} / 10)", f"{HORA} % 10", "[MINUTE_TENS_DIGIT]", "[MINUTE_UNITS_DIGIT]")


def paleta(tema, cor=None):
    """As cores dos indicadores; com cor, todos usam só ela (a do texto = neutro)."""
    return TEMAS[tema] | {"escuro": tema == "escuro", "cor": cor, "apagado": 80 if cor else 130}


def el(pai, tag, texto=None, **attrs):
    e = ET.SubElement(pai, tag, {k: str(v) for k, v in attrs.items()})
    e.text = texto
    return e


def ambiente(e, alpha=0):
    # na metade do tempo: a tela congela antes do fim da transição e a arte ficava acesa, fraca, até o outro minuto
    el(e, "Variant", mode="AMBIENT", target="alpha", value=alpha, duration="0.5")


def grupo(pai, nome, **extra):
    return el(pai, "Group", name=nome, x=0, y=0, width=480, height=480, **extra)


def imagem(pai, res, x, y, w, h, **extra):
    p = el(pai, "PartImage", x=x, y=y, width=w, height=h, **extra)
    el(p, "Image", resource=res)
    return p


def condicao(pai, casos, padrao):
    """casos: [(expressão, função que desenha no nó)], padrao: função."""
    c = el(pai, "Condition")
    ex = el(c, "Expressions")
    for i, (expr, _) in enumerate(casos):
        el(ex, "Expression", expr, name=f"c{i}")
    for i, (_, desenha) in enumerate(casos):
        desenha(el(c, "Compare", expression=f"c{i}"))
    padrao(el(c, "Default"))


CASA = 600  # largura de cada casa da fita da vez: a tela (480) e uma folga, porque a imagem esticada borra na emenda


def _da_vez(g, n, k):
    """Máscara que só deixa ver o grupo quando é a vez da arte k: o minuto do relógio menos os minutos à vista (mod n).
    Os minutos à vista são o quadro da animação, que o relógio só passa adiante com o mostrador aberto e a tela
    acesa. Nenhuma conta lê esse quadro, então cada um é uma fita de n casas com só a sua cheia (imagem vez<i>), e
    a fita anda conforme o minuto do relógio. Dois quadros iguais porque um só dá divisão por zero."""
    p = el(g, "PartAnimatedImage", name=f"vez{k}", x=0, y=0, width=10 * n, height=8,
           pivotX=0, pivotY=0, scaleX=CASA // 10, scaleY=60, renderMode="MASK")
    el(p, "Transform", target="x",
       value=f"{(480 - CASA) // 2} - {CASA} * (([HOUR_0_23] * 60 + [MINUTE] + {n - k}) % {n})")
    el(p, "AnimationController", play="ON_NEXT_HOUR", beforePlaying="FIRST_FRAME")
    lista = el(p, "AnimatedImages", change="ON_NEXT_MINUTE")
    for i in range(n):
        seq = el(lista, "SequenceImages")
        for _ in range(2):
            el(seq, "Image", resource=f"vez{i}")


def por_arte(pai, n, troca, desenha):
    """Uma arte de cada vez. troca: "minuto" ou "acordar" (outra depois de um tempo sem olhar).
    Acordar: o aviso ON_VISIBLE também vem ao voltar de um menu, e nada no formato separa os dois casos. Por
    isso a vez é o minuto do relógio menos os minutos à vista: parada com a tela acesa, anda com ela apagada."""
    if n == 1:
        desenha(pai, 0)
    elif troca == "minuto":
        condicao(pai, [(f"[MINUTE] % {n} == {k}", lambda no, k=k: desenha(no, k)) for k in range(1, n)],
                 lambda no: desenha(no, 0))
    else:
        for k in range(n):
            g = grupo(pai, f"arte{k}")
            desenha(grupo(g, f"desenho{k}"), k)
            _da_vez(g, n, k)


def sufixo(k):
    """O que diferencia os arquivos da arte k; a primeira usa os nomes simples."""
    return f"_arte{k}" if k else ""


def _fonte(pai, tamanho, cor, conteudo, exprs):
    f = el(pai, "Font", family="SYNC_TO_DEVICE", size=tamanho, color=cor, weight="BOLD")
    if not exprs:
        f.text = conteudo
        return
    t = el(f, "Template", conteudo)
    for e in exprs:
        el(t, "Parameter", expression=e)


def texto(pai, x, y, w, h, conteudo, tamanho, cor, exprs=()):
    _fonte(el(el(pai, "PartText", x=x, y=y, width=w, height=h), "Text", align="CENTER"), tamanho, cor, conteudo, exprs)


def _digitos(pai, cfg, prefixo, suf, cor=None, margem=0):
    for pos, (x, y, w, h) in enumerate(cfg["digitos"]):
        def desenha(n, pos=pos, x=x, y=y, w=w, h=h):
            def f(no):
                extra = {"tintColor": cor} if cor else {}
                imagem(no, f"{prefixo}{pos}_{n}{suf}", x - margem, y - margem, w + 2 * margem, h + 2 * margem, **extra)
            return f
        outros = [(f"{FONTES_DIGITO[pos]} == {n}", desenha(n)) for n in POSSIVEIS[pos][1:]]
        condicao(pai, outros, desenha(POSSIVEIS[pos][0]))


def _pontos(pai, cfg, suf, cor):
    if not cfg["dois_pontos"]:
        return
    imagem(pai, f"dois_pontos{suf}", *area_pontos(cfg), tintColor=cor)


def _valor(no, valor, f):
    """f(nó, formato, expressões) desenha o texto; se nenhuma condição vale, "--"."""
    (cond, formato, exprs), *_ = valor.casos
    if cond is None:
        return f(no, formato, exprs)
    condicao(no, [(c, lambda n, fo=fo, ex=ex: f(n, fo, ex)) for c, fo, ex in valor.casos], lambda n: f(n, "--", ()))


def _curvo(no, p, formato, exprs):
    ang, meia = p["ang"], p["meia"]
    # no sentido anti-horário o texto vai do ângulo maior para o menor; invertido, cai do outro lado
    ini, fim, direcao = ((ang + meia, ang - meia, "COUNTER_CLOCKWISE") if 90 < ang < 270
                         else (ang - meia, ang + meia, "CLOCKWISE"))
    parte = el(no, "PartText", x=0, y=0, width=480, height=480)
    tc = el(parte, "TextCircular", centerX=240, centerY=240, width=448, height=448,
            startAngle=ini, endAngle=fim, align="CENTER", direction=direcao)
    _fonte(tc, p["tam"], p["cor"], formato, exprs)


def _forma(no, tag, cor, **geo):
    p = el(no, "PartDraw", x=0, y=0, width=480, height=480)
    el(el(p, tag, **geo), "Fill", color=cor)


def _peca(no, p):
    tipo = p["p"]
    if tipo == "caixa":
        _forma(no, "RoundRectangle", p["cor"], x=p["x"], y=p["y"], width=p["w"], height=p["h"],
               cornerRadiusX=p["raio"], cornerRadiusY=p["raio"])
    elif tipo == "disco":
        _forma(no, "Ellipse", p["cor"], x=p["cx"] - p["r"], y=p["cy"] - p["r"], width=2 * p["r"], height=2 * p["r"])
    elif tipo == "arco":
        parte = el(no, "PartDraw", x=0, y=0, width=480, height=480, **({} if p["alfa"] == 255 else {"alpha": p["alfa"]}))
        fim = p["a0"] + 0.5 if p["fracao"] else p["a1"]  # mesmo em zero sobra um ponto
        arco = el(parte, "Arc", centerX=p["cx"], centerY=p["cy"], width=2 * p["r"], height=2 * p["r"],
                  startAngle=p["a0"], endAngle=fim)
        el(arco, "Stroke", color=p["cor"], thickness=p["esp"], cap="ROUND")
        if p["fracao"]:
            el(arco, "Transform", target="endAngle",
               value=f"{fim} + {round(p['a1'] - fim, 2)} * clamp({p['fracao']}, 0, 1)")
    elif tipo == "risco":
        parte = el(no, "PartDraw", x=0, y=0, width=480, height=480)
        (x0, y0), (x1, y1) = ind._polar(p["ang"], ind.RAIO - 10), ind._polar(p["ang"], ind.RAIO + 10)
        el(el(parte, "Line", startX=round(x0, 1), startY=round(y0, 1), endX=round(x1, 1), endY=round(y1, 1)),
           "Stroke", color=p["cor"], thickness=7, cap="ROUND")
        if p["n"] is not None:  # acendem até o valor
            el(parte, "Transform", target="alpha",
               value=f"clamp({p['fracao']}, 0, 1) * {ind.RISCOS} > {p['n']} ? 255 : {p['apagado']}")
    elif tipo == "icone":
        def desenha(n, nome):
            tinta = {"tintColor": p["cor"]} if p["cor"] else {}
            lado = p["tam"]
            imagem(n, nome if nome.startswith("[") else f"ico_{nome}", round(p["cx"] - lado / 2), round(p["cy"] - lado / 2),
                   lado, lado, **tinta)
        if isinstance(p["icone"], str):
            return desenha(no, p["icone"])
        *casos, (_, reserva) = p["icone"]
        condicao(no, [(c, lambda n, nome=nome: desenha(n, nome)) for c, nome in casos], lambda n: desenha(n, reserva))
    elif tipo == "texto":
        alto = round(p["tam"] * 1.4)
        _valor(no, p["valor"], lambda n, fo, ex: texto(n, round(p["cx"] - p["w"] / 2), round(p["cy"] - alto / 2),
                                                      round(p["w"]), alto, fo, p["tam"], p["cor"], ex))
    else:
        _valor(no, p["valor"], lambda n, fo, ex: _curvo(n, p, fo, ex))


def _nativos(no, lugares, t):
    for lugar, i in lugares.items():
        if isinstance(i, str):
            g = grupo(no, f"ind_{lugar}")
            for p in ind.pecas(ind.CATALOGO[i], lugar, t):
                _peca(g, p)


def _encaixe(cena, lugar, app, ts, troca):
    """Um indicador de outro app: o relógio pede os dados a ele e desenha igual aos nativos.
    ts: a paleta em cada arte (None = não o usa e o cobre)."""
    # o relógio guarda a escolha pelo número do encaixe: outro app no lugar precisa de outro número
    slot = zlib.crc32(f"{lugar} {app['app']}".encode()) & 0x7FFFFFFF
    # enquanto o app não manda dado, a vez aqui dentro não anda e fica diferente da vez das artes (visto no
    # Wear OS 7): por isso só a cor depende dela, e toda arte desenha algo
    dono = next(t for t in ts if t)
    ts = [t or dono for t in ts]
    if all(t == dono for t in ts):
        ts = [dono]
    tipos = ind.tipos_do_app(app)
    s = el(cena, "ComplicationSlot", slotId=slot, name=lugar, displayName=f"lugar_{lugar}",
           supportedTypes=" ".join([*tipos, "EMPTY"]), x=0, y=0, width=480, height=480, isCustomizable="FALSE")
    ambiente(s)
    el(s, "DefaultProviderPolicy", primaryProvider=app["app"], primaryProviderType=tipos[0],
       defaultSystemProvider="EMPTY", defaultSystemProviderType="EMPTY")
    _, forma, geo = ind.LUGARES[lugar]
    if forma == "canto":  # o relógio recorta o que sai daqui: width é a borda de fora, a espessura vai para dentro
        el(s, "BoundingArc", centerX=240, centerY=240, width=480, height=480, thickness=60,
           startAngle=geo[0] - 4, endAngle=geo[1] + 4, isRoundEdge="TRUE")
    elif forma == "faixa":
        el(s, "BoundingBox", x=160, y=geo[0] - 26, width=160, height=52)
    else:
        r = ind.RAIO_REDONDO + 2
        el(s, "BoundingOval", x=geo[0] - r, y=geo[1] - r, width=2 * r, height=2 * r)
    for tipo in tipos:
        c = el(s, "Complication", type=tipo)

        def desenha(no, k, tipo=tipo):
            for p in ind.pecas(ind.de_app(app, tipo), lugar, ts[k]):
                _peca(no, p)
        por_arte(c, len(ts), troca, desenha)


def apps(cfgs):
    """{lugar: app}. O encaixe de um lugar é um só para todas as artes: vale o app da primeira que põe um ali."""
    r = {}
    for c in cfgs:
        for lugar, i in c["lugares"].items():
            if isinstance(i, dict):
                r.setdefault(lugar, i)
    if len(r) > ind.MAXIMO_APPS:
        raise ValueError(f"o relógio aceita até {ind.MAXIMO_APPS} indicadores de outros apps")
    return r


def cobertos(cfg, dos_apps):
    """Os lugares com indicador de app que esta arte não usa: ela desenha por cima (ver a imagem "tampa")."""
    return [lugar for lugar in dos_apps if not isinstance(cfg["lugares"].get(lugar), dict)]


def xml(cfg, outras=(), troca="acordar"):
    """outras: cfgs das artes que se revezam com a primeira; troca: ver por_arte."""
    cfgs = [cfg, *outras]
    n = len(cfgs)
    ts = [paleta(c["tema"], c.get("cor_indicadores")) for c in cfgs]
    dos_apps = apps(cfgs)
    wf = ET.Element("WatchFace", width="480", height="480")
    el(wf, "Metadata", key="CLOCK_TYPE", value="DIGITAL")
    el(wf, "Metadata", key="PREVIEW_TIME", value="10:08:32")
    cena = el(wf, "Scene", backgroundColor="#000000")

    g = grupo(cena, "interativo")
    ambiente(g)

    def desenho(no, k):
        c, suf = cfgs[k], sufixo(k)
        imagem(no, f"fundo{suf}", 0, 0, 480, 480)
        _digitos(no, c, "h", suf, c["cor_contorno"], margem=8)
        _digitos(no, c, "d", suf, c["cor_hora"])
        _pontos(no, c, suf, c["cor_hora"])
        imagem(no, f"frente{suf}", 0, 0, 480, 480)

    def por_cima(no, k):
        if cobertos(cfgs[k], dos_apps):
            tampa = grupo(no, f"tampa{k}")
            desenho(tampa, k)
            imagem(tampa, f"tampa{sufixo(k)}", 0, 0, 480, 480, renderMode="MASK")
        _nativos(no, cfgs[k]["lugares"], ts[k])

    if dos_apps:
        por_arte(g, n, troca, desenho)
        for lugar, app in dos_apps.items():
            _encaixe(cena, lugar, app, [t if isinstance(c["lugares"].get(lugar), dict) else None
                                        for c, t in zip(cfgs, ts)], troca)
        g = grupo(cena, "por_cima")
        ambiente(g)
        por_arte(g, n, troca, por_cima)
    else:
        por_arte(g, n, troca, lambda no, k: (desenho(no, k), por_cima(no, k)))

    a = grupo(cena, "so_ambiente", alpha=0)
    ambiente(a, 150)

    def escurecido(no, k):
        _digitos(no, cfgs[k], "a", sufixo(k))
        _pontos(no, cfgs[k], sufixo(k), "#FFFFFF")
    por_arte(a, n, troca, escurecido)
    ET.indent(wf)
    return ET.tostring(wf, encoding="unicode")
