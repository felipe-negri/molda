import numpy as np
from PIL import Image
from mostrador import imagem


def test_enquadrar_completa_fora_da_arte_com_a_cor_do_fundo():
    img = Image.new("RGB", (100, 200), (250, 250, 250))
    out = imagem.enquadrar(img, [-50, 0, 200])
    assert out.size == (480, 480)
    assert out.getpixel((10, 240)) == (250, 250, 250)


def test_recorte_nenhum_e_cor():
    img = Image.new("RGB", (480, 480), (128, 128, 128))
    img.paste((255, 0, 0), (100, 100, 200, 200))
    assert np.array(imagem.recorte(img, {"recorte": "nenhum"})).max() == 0
    m = imagem.recorte(img, {"recorte": "cor"})
    assert m.getpixel((150, 150)) == 255 and m.getpixel((300, 300)) == 0


def test_recorte_caixa_zera_fora_e_esmaece_o_topo():
    cheia = Image.new("L", (480, 480), 255)
    m = imagem.recorte(Image.new("RGB", (480, 480)), {"recorte": "modelo", "recorte_caixa": [100, 200, 470, 470]}, cheia)
    assert m.getpixel((50, 300)) == 0 and m.getpixel((200, 100)) == 0
    assert m.getpixel((200, 200)) == 0 and m.getpixel((200, 300)) == 255
