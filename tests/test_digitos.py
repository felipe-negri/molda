import math
import numpy as np
from PIL import Image
from mostrador import digitos, layout


def test_pior_visivel():
    livre = np.zeros((480, 480), bool)
    rect = [100, 100, 66, 150]
    assert digitos.pior_visivel(livre, rect, 1)[0] == 1.0
    meio = livre.copy()
    meio[100:175] = True
    fracao, d = digitos.pior_visivel(meio, rect, 1)
    assert 0.2 < fracao < 0.8 and d in "0123456789"


def test_busca_fica_dentro_do_anel():
    digs, _ = layout.escolher(np.zeros((480, 480), bool))
    for x, y, w, h in digs:
        assert y >= layout.TOPO and y + h <= layout.BASE_Y
        assert all(math.hypot(px - 240, py - 240) <= 208 for px in (x, x + w) for py in (y, y + h))


def test_busca_desiste_se_o_assunto_cobre_tudo():
    assert layout.escolher(np.ones((480, 480), bool)) is None


def test_tampar_o_que_diferencia_os_numeros_derruba_a_leitura():
    rect = [100, 100, 66, 150]
    frente = np.zeros((480, 480), bool)
    assert digitos.distinguivel(frente, rect, 1) == 1.0
    frente[170:250, 100:133] = True  # canto de baixo à esquerda: é o que separa 8 de 9
    assert digitos.distinguivel(frente, rect, 1) < layout.MIN_DISTINTO
    assert digitos.pior_visivel(frente, rect, 1)[0] > 0.6  # só a área não pegaria isso


def test_cada_digito_se_molda_sozinho():
    frente = np.zeros((480, 480), bool)
    frente[260:, 150:250] = True  # assunto baixo só embaixo do segundo dígito
    digs, _ = layout.escolher(frente)
    assert len({h for _, _, _, h in digs}) > 1
    assert not any(frente[y:y + h, x:x + w].any() for x, y, w, h in digs)  # nenhum encosta no assunto


def test_esticar_o_numero_nao_engrossa_o_traco():
    haste = lambda h: (np.array(digitos.glifo("0", 62, h))[h // 2] > 127).sum()
    assert abs(int(haste(100)) - int(haste(280))) <= 1


def test_toda_fonte_e_espessura_tem_dez_numeros_distintos():
    for fonte in digitos.FONTES:
        for t in (0.14, 0.34):  # os limites do controle no app
            gs = [np.array(digitos.glifo(str(n), 40, 60, t, fonte)) > 127 for n in range(10)]
            for i, a in enumerate(gs):
                assert all((a ^ b).sum() > 0.05 * a.sum() for b in gs[i + 1:]), (fonte, t, i)


def test_tamanho_escolhido_fica_na_area_livre():
    frente = np.zeros((480, 480), bool)
    frente[190:, 170:300] = True
    for assunto in (frente, np.pad(np.ones((480, 230), bool), ((0, 0), (0, 250)))):  # uma linha e duas linhas
        digs, pontos = layout.escolher(assunto)
        for escala in (0.35, 0.8, 1.2, 1.4):
            novos, novos_pontos = layout.redimensionar(digs, pontos, escala)
            assert (novos[0][2] > digs[0][2]) == (escala > 1)
            assert bool(novos_pontos) == bool(pontos)
            for x, y, w, h in novos:
                assert y >= layout.TOPO and y + h <= layout.BASE_Y
                assert all(np.hypot(a - 240, b - 240) <= layout.RAIO + 2 for a in (x, x + w) for b in (y, y + h))
            a, b, c, d = novos
            assert a[0] + a[2] < b[0] and c[0] + c[2] < d[0]
            assert b[0] + b[2] < c[0] if pontos else a[1] + a[3] < c[1] and b[1] + b[3] < d[1]
    assert layout.redimensionar(digs, pontos, 1) == (digs, pontos)


def test_hora_aumentada_que_sumiria_atras_do_assunto_vai_para_a_frente():
    m = np.zeros((480, 480), np.uint8)
    m[200:] = 255  # "só a base"
    cfg = {"recorte": "modelo", "tamanho": 1}
    assert not layout.posicionar(cfg, Image.fromarray(m))[1]
    cfg = {"recorte": "modelo", "tamanho": 1.4}
    mascara, na_frente = layout.posicionar(cfg, Image.fromarray(m))
    assert na_frente and not mascara.getbbox() and cfg["recorte"] == "nenhum"


def _confere(digs, pontos):
    for x, y, w, h in digs:
        assert y >= layout.TOPO and y + h <= layout.BASE_Y
        assert all(np.hypot(a - 240, b - 240) <= layout.RAIO + 2 for a in (x, x + w) for b in (y, y + h))
    a, b, c, d = digs
    assert a[0] + a[2] < b[0] and c[0] + c[2] < d[0]
    assert b[0] + b[2] < c[0] if pontos else a[1] + a[3] < c[1] and b[1] + b[3] < d[1]


def test_formato_padrao_e_lugar_escolhido():
    meio = np.zeros((480, 480), np.uint8)
    meio[190:, 170:300] = 255
    lado = np.zeros((480, 480), np.uint8)
    lado[:, :230] = 255
    for m in (meio, lado):
        for hora in (None, [240, 120], [300, 150], [10, 10], [470, 470]):
            for tamanho in (0.35, 0.7, 1, 1.4):
                cfg = {"recorte": "modelo", "tamanho": tamanho, "hora": hora, "formato": "padrao"}
                layout.posicionar(cfg, Image.fromarray(m))
                _confere(cfg["digitos"], cfg["dois_pontos"])
                assert len({h for *_, h in cfg["digitos"]}) == 1  # nenhum esticado
                cfg["formato"] = "moldado"
                layout.posicionar(cfg, Image.fromarray(m))
                _confere(cfg["digitos"], cfg["dois_pontos"])


def test_hora_fica_onde_foi_posta_e_se_molda_ali():
    m = np.zeros((480, 480), np.uint8)
    m[230:, 200:280] = 255
    cfg = {"recorte": "modelo", "tamanho": 0.6, "hora": [250, 150]}
    _, na_frente = layout.posicionar(cfg, Image.fromarray(m))
    assert abs(cfg["lugar"][0] - 250) <= 2 and cfg["lugar"][1] == 150 and not na_frente
    frente = m > 0
    assert not any(frente[y:y + h, x:x + w].any() for x, y, w, h in cfg["digitos"])
    assert len({h for *_, h in cfg["digitos"]}) > 1
