"""O que o app do celular chama (Chaquopy): tudo entra e sai como arquivo ou texto JSON."""
import io
import json
import tempfile
import zipfile
from pathlib import Path

import numpy as np
from PIL import Image, ImageChops, ImageDraw, ImageFilter, ImageOps

from . import auto, imagem, indicadores, layout, previa, recursos

N = 480
LADO_MAXIMO = 1600
MAXIMO = 12  # artes que se revezam num mostrador: o validador do Google aceita 100 MB de imagens abertas, uns 7 por arte
CIRCULO = np.hypot(*(np.mgrid[0:N, 0:N] - N // 2)) <= N // 2
FRENTES = {"assunto": "modelo", "base": "modelo", "cores": "cor", "nada": "nenhum"}
BASE = [0, 200, N, N]  # "só a base": o assunto aparece na frente daqui para baixo


def _sem_moldura(img):
    """Tira a margem lisa em volta de uma ilustração (ela viraria uma faixa na borda do mostrador)."""
    a = np.asarray(img, float)
    anel = np.concatenate([a[:3].reshape(-1, 3), a[-3:].reshape(-1, 3), a[:, :3].reshape(-1, 3), a[:, -3:].reshape(-1, 3)])
    cor = np.median(anel, axis=0)
    igual = (np.abs(a - cor).max(axis=2) < 28)
    cortes = []
    for linhas in (igual.mean(axis=0), igual.mean(axis=1), igual.mean(axis=0)[::-1], igual.mean(axis=1)[::-1]):
        fim = int(len(linhas) * 0.09)
        n = next((i for i, v in enumerate(linhas[:fim]) if v < 0.5), None)
        if not n:  # sem moldura deste lado, ou é o próprio fundo liso, que não acaba
            return img
        cortes.append(n + len(linhas) // 200)  # folga para borda irregular
    e, c, d, b = cortes
    return img.crop((e, c, img.width - d, img.height - b))


def preparar(origem, destino):
    """Gira pela orientação da câmera e reduz. Devolve o enquadramento inicial (foto inteira, centrada)."""
    img = ImageOps.exif_transpose(Image.open(origem)).convert("RGB")
    img = _sem_moldura(img)
    img.thumbnail((LADO_MAXIMO, LADO_MAXIMO), Image.LANCZOS)
    img.save(destino)
    lado = min(img.size)
    return json.dumps({"largura": img.width, "altura": img.height,
                       "enquadramento": [(img.width - lado) // 2, (img.height - lado) // 2, lado]})


def _sem_respingos(mascara):
    """Tira do recorte as ilhas pequenas (bolhas, gotas): soltas, elas só atrapalham a hora."""
    mascara = mascara.convert("L")
    pequena = mascara.resize((mascara.width // 8, mascara.height // 8), Image.BOX).point(lambda v: 255 if v > 60 else 0)
    ilhas = []
    while True:
        a = np.asarray(pequena)
        if not (a == 255).any():
            break
        y, x = np.unravel_index((a == 255).argmax(), a.shape)
        antes = a == 128
        ImageDraw.floodfill(pequena, (int(x), int(y)), 128)
        ilhas.append((np.asarray(pequena) == 128) & ~antes)
    if len(ilhas) < 2:
        return mascara
    maior = max(i.sum() for i in ilhas)
    fica = np.any([i for i in ilhas if i.sum() >= 0.015 * maior], axis=0)
    fica = Image.fromarray((fica * 255).astype(np.uint8)).filter(ImageFilter.MaxFilter(3)).resize(mascara.size, Image.NEAREST)
    return ImageChops.darker(mascara, fica)


def _camadas(cfg):
    """Arte 480x480 e a máscara do que passa na frente, já com os retoques do pincel."""
    arte = imagem.enquadrar(Image.open(cfg["foto"]).convert("RGB"), cfg["enquadramento"])
    cheia = None
    if cfg.get("mascara"):
        x0, y0, lado = cfg["enquadramento"]
        cheia = _sem_respingos(Image.open(cfg["mascara"])).crop((x0, y0, x0 + lado, y0 + lado)).resize((N, N))
    frente = cfg["frente"] if cheia or FRENTES[cfg["frente"]] != "modelo" else "nada"
    modo = {"recorte": FRENTES[frente]} | ({"recorte_caixa": BASE} if frente == "base" else {})
    mascara = imagem.recorte(arte, modo, cheia)
    if cfg.get("pincel"):  # 255 = passa na frente, 0 = fica atrás, 128 = como estava
        traco = Image.open(cfg["pincel"]).convert("L").resize((N, N), Image.NEAREST)
        mascara = Image.composite(Image.new("L", (N, N), 255), mascara, traco.point(lambda v: 255 if v > 200 else 0))
        mascara = Image.composite(Image.new("L", (N, N)), mascara, traco.point(lambda v: 255 if v < 60 else 0))
    return arte, mascara


def _bordas_lisas(img):
    """Quais lados da foto (esquerda, cima, direita, baixo) podem ser continuados com uma cor só."""
    a = np.asarray(img.convert("L"), float)
    return [bool((np.abs(f - np.median(f)) < 16).mean() > 0.93) for f in (a[:, :6], a[:6], a[:, -6:], a[-6:])]


def encaixar(foto, mascara):
    """Procura o enquadramento em que a hora fica atrás do assunto.
    Devolve {enquadramento, frente} em JSON; frente "nada" se nenhum serve ou não há assunto."""
    img = Image.open(foto).convert("RGB")
    w, h = img.size
    cheia = _sem_respingos(Image.open(mascara)).point(lambda v: 255 if v > 127 else 0)
    menor = min(w, h)
    centro = [(w - menor) // 2, (h - menor) // 2, menor]
    caixa = cheia.getbbox()
    if not caixa:
        return json.dumps({"enquadramento": centro, "frente": "nada"})
    meio = (caixa[0] + caixa[2]) / 2
    lisas = _bordas_lisas(img)

    candidatos = [centro]
    for zoom, lugares in ((0.8, (0.3, 0.5, 0.7)), (1.0, (0.5,)), (1.3, (0.3, 0.5, 0.7)), (1.6, (0.5,))):
        lado = round(menor * zoom)
        for onde in lugares:  # em que ponto da largura do círculo fica o assunto
            x0 = round(meio - onde * lado)
            if lado <= w:
                x0 = min(max(x0, 0), w - lado)
            for topo in (0.3, 0.42, 0.54, 0.66):  # altura do círculo em que começa o assunto
                y0 = round(min(max(caixa[1] - topo * lado, -0.35 * lado), max(h - lado, 0)))
                candidatos.append([x0, y0, lado])
    candidatos = [q for q in candidatos if all(
        lisa for lisa, sobra in zip(lisas, (q[0] < 0, q[1] < 0, q[0] + q[2] > w, q[1] + q[2] > h)) if sobra)
        or q == centro]

    total = np.count_nonzero(np.asarray(cheia))
    ys, xs = np.nonzero(np.asarray(cheia))
    centro_x, cabeca = xs.mean(), ys.min()
    solto = cabeca > 0.08 * h  # o assunto não encosta no topo: ali está a cabeça
    cabe = min(total, np.count_nonzero(CIRCULO) * (menor / N) ** 2)  # assunto maior que o mostrador não cabe todo

    def nota(quadro, frente, tampada):
        """Primeiro a composição (assunto à mostra, no lugar, sem bloco em cima), depois o tamanho da hora."""
        x0, y0, lado = quadro
        m = cheia.crop((x0, y0, x0 + lado, y0 + lado)).resize((N, N))
        assunto = np.asarray(m) > 127
        dentro = np.count_nonzero(assunto[CIRCULO]) * (lado / N) ** 2
        sob_blocos = (assunto[26:74, 164:316].sum() + assunto[404:452, 164:316].sum()) / max(assunto.sum(), 1)
        if frente == "base":
            m = imagem.recorte(None, {"recorte": "modelo", "recorte_caixa": BASE}, m)
        achado = layout.avaliar(np.asarray(m) > 127, tampada)
        if not achado:
            return 0
        aparece = min(dentro / cabe, 1)
        coberto = (max(0, min(x0 + lado, w) - max(x0, 0)) * max(0, min(y0 + lado, h) - max(y0, 0))) / lado ** 2
        if solto:  # cabeça inteira, entre o alto e o meio, para a hora ficar em cima
            topo = (cabeca - y0) / lado
            fora = 3 * max(0.1 - topo, 0) + max(topo - 0.5, 0)
        else:  # composição que toma a altura toda: o meio que o artista escolheu
            fora = abs(y0 + lado / 2 - h / 2) / lado
        fora += abs((centro_x - x0) / lado - 0.5)
        return achado[0] ** 0.5 * aparece * coberto ** 0.5 * (1 - 0.6 * sob_blocos) * max(1 - 2.5 * fora, 0.05)

    # o assunto inteiro na frente vale mais; "só a base" ganha quando o outro estraga a composição
    for tampada in (False, True):  # números tampados só se nenhum enquadramento deixa a hora livre
        valor, frente, quadro = max((nota(q, f, tampada) * peso, f, q)
                                    for f, peso in (("assunto", 1), ("base", 0.6)) for q in candidatos)
        if valor:
            break
    if not valor:
        frente, quadro = "nada", centro
    return json.dumps({"enquadramento": quadro, "frente": frente})


def montar(pedido, saida_previa):
    """pedido (JSON): foto, mascara, enquadramento, frente, pincel, cor, tema, indicadores ("coloridos", "neutros", "imagem" ou #rrggbb),
    lugares ({lugar: id de indicador ou o dicionário de um app}; sem ele, a disposição inicial),
    tamanho (1 = automático), espessura, fonte, formato ("padrao" = números iguais), hora ([centro x, topo], ou
    nada para o lugar automático), agora ({hora: "HHMM", dia, semana, mes} para mostrar), saida_mascara, saida_fundo e saida_hora (as partes da prévia, para arrastar).
    Devolve o cfg completo (JSON) e grava a prévia."""
    p = json.loads(pedido)
    cfg = {"nome": "foto", "rotulo": "Molda", "foto": p["foto"], "mascara": p.get("mascara"),
           "enquadramento": p["enquadramento"], "frente": p.get("frente", "assunto"), "pincel": p.get("pincel"),
           "tamanho": p.get("tamanho"), "espessura": p.get("espessura"), "fonte": p.get("fonte"),
           "hora": p.get("hora"), "formato": p.get("formato")}
    arte, mascara = _camadas(cfg)
    cfg["recorte"] = FRENTES[cfg["frente"]]
    if p.get("saida_mascara"):  # o que o usuário escolheu para passar na frente, para mostrar na tela
        mascara.save(p["saida_mascara"])
    cfg["lugares"] = p.get("lugares")
    if cfg["lugares"] is None:
        cfg["lugares"] = indicadores.lugares_padrao(auto.data_embaixo(mascara))
    mascara, cfg["hora_na_frente"] = layout.posicionar(cfg, mascara)
    cfg["tema"] = p.get("tema") or auto.tema(arte)
    cfg["cor_indicadores"] = auto.cor_indicadores(arte, cfg["tema"], p.get("indicadores") or "coloridos")
    cor, borda = auto.cor_hora(arte, mascara, cfg["digitos"])
    if p.get("cor"):
        cor = p["cor"]
        borda = "#101014" if auto._lum(previa._rgb(cor)) > 0.3 else "#ffffff"
    cfg["cor_hora"], cfg["cor_contorno"] = cor, borda
    agora = p.get("agora") or previa.AGORA
    previa.desenhar(cfg, arte, mascara, agora).save(saida_previa)
    if p.get("saida_hora"):
        previa.so_fundo(cfg, arte, agora).save(p["saida_fundo"])
        previa.so_hora(cfg, agora).save(p["saida_hora"])
    return json.dumps(cfg)


def _prontas(cfg):
    """As camadas de um cfg que montar já preencheu."""
    arte, mascara = _camadas(cfg)
    return arte, Image.new("L", (N, N)) if cfg["hora_na_frente"] else mascara


def atualizar(cfg, agora, saida_previa):
    """Redesenha a prévia de uma arte pronta com a hora de agora (JSON)."""
    cfg = json.loads(cfg)
    previa.desenhar(cfg, *_prontas(cfg), json.loads(agora)).save(saida_previa)


def catalogo():
    """Os indicadores e os lugares, para o app do celular montar as telas (JSON)."""
    simbolos = indicadores.SIMBOLOS
    return json.dumps({
        "maximo_apps": indicadores.MAXIMO_APPS,
        "lugares": [{"id": p, "nome": nome, "forma": forma, "geo": geo} for p, (nome, forma, geo) in indicadores.LUGARES.items()],
        "indicadores": [{"id": i.id, "nome": i.nome, "grupo": i.grupo, "sobre": i.sobre,
                         "icone": i.icone if isinstance(i.icone, str) else i.icone[-1][1]} for i in indicadores.CATALOGO.values()],
        "simbolos": simbolos})


def amostra(ind, lugar, tema, cor, agora, saida):
    """Um indicador sozinho no lugar dele, em fundo transparente e recortado: o que a lista de escolha mostra."""
    S = previa.S
    base = Image.new("RGBA", (N * S, N * S))
    previa.indicador(base, json.loads(ind), lugar, previa.wff.paleta(tema, cor), json.loads(agora))
    base.crop(base.getbbox()).save(saida)


def empacotar(cfg, molde, saida, troca="acordar", *outras):
    """APK sem assinatura: o molde com as imagens e o XML desta arte e das outras que se revezam com ela
    quando o relógio acorda ou a cada "minuto"."""
    artes = [(c, *_prontas(c)) for c in map(json.loads, (cfg, *outras))]
    with tempfile.TemporaryDirectory() as tmp:
        res = Path(tmp)
        recursos.gerar(*artes[0], res, artes[1:], troca)
        # JPEG com nome .png: o nome é fixo no molde e o Android reconhece pelo conteúdo
        for foto in (res / "drawable" / "preview.png", *(res / "drawable").glob("fundo*.png")):
            Image.open(foto).convert("RGB").save(foto, "JPEG", quality=92, subsampling=0)
        novos = {f"res/drawable/{p.name}": p for p in (res / "drawable").glob("*.png")}
        novos["res/raw/watchface.xml"] = res / "raw" / "watchface.xml"
        vazia = io.BytesIO()
        Image.new("L", (1, 1)).save(vazia, "PNG")
        with zipfile.ZipFile(molde) as z, zipfile.ZipFile(saida, "w") as out:
            no_molde = set(z.namelist())
            if set(novos) - no_molde:
                raise ValueError(f"o molde não tem: {sorted(set(novos) - no_molde)}")
            for info in z.infolist():
                if info.filename.startswith("META-INF/"):
                    continue
                if info.filename in novos:
                    dados = novos[info.filename].read_bytes()
                elif info.filename.startswith("res/drawable/"):
                    dados = vazia.getvalue()  # lugar de arte que este mostrador não usa
                else:
                    dados = z.read(info)
                out.writestr(info, dados)  # mantém o tipo de compressão (resources.arsc fica sem)
