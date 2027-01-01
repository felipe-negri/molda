<p align="center"><img src="app/marca/marca.svg" width="112" alt="Ícone do Molda: um m cujas pernas param onde a arte começa"></p>
<h1 align="center">Molda</h1>
<p align="center"><b>Molda a hora à sua arte.</b><br>
Escolha uma imagem no celular e ela vira o mostrador do relógio, com os números passando por trás do desenho.</p>
<p align="center">
<a href="https://github.com/felipe-negri/molda/releases/latest"><b>Baixar o app</b></a> ·
<a href="https://github.com/felipe-negri/molda/releases/download/v2.2/molda.mp4">Ver o vídeo (45 s)</a> ·
<a href="https://github.com/felipe-negri/molda/releases/download/v2.2/molda-vertical.mp4">Vídeo em pé</a> ·
<a href="#aparelhos-testados">Aparelhos testados</a>
</p>
<p align="center"><a href="https://github.com/felipe-negri/molda/releases/download/v2.2/molda.mp4"><img src="docs/imagens/molda.gif" width="640" alt="O relógio troca de arte: autorretrato de Van Gogh, A noite estrelada, o cavalo azul de Franz Marc, o flamingo de Audubon, a onda de Hokusai e a lebre de Dürer, cada um com a hora encaixada no desenho"></a></p>

> **In English:** Molda is an open-source Android + Wear OS app that turns any picture into a watch face. It cuts out the subject on the phone, stretches or shortens each digit so the time sits behind the artwork, and pushes the result to the watch with Watch Face Push. Needs Android 12+ and Wear OS 6+. The app and the docs are in Brazilian Portuguese.

## O que ele faz

- **Os números se moldam à arte.** O app separa o desenho do fundo no próprio celular. Cada algarismo estica ou encolhe sozinho até onde o desenho começa, sem engrossar o traço.
- **Tudo pode ser ajustado.** Enquadramento, recorte (com pincel para corrigir com o dedo), fonte, tamanho, espessura, posição e cor da hora.
- **18 indicadores em 10 lugares.** Quatro cantos, duas faixas e quatro redondos. Qualquer lugar pode ser trocado ou ficar vazio.
- **Indicadores dos apps do relógio.** Até 8 dos lugares podem receber o que os apps instalados no relógio oferecem.
- **Cores dos indicadores.** Coloridos, neutros ou na cor da imagem, sobre fundo claro ou escuro.
- **Coleções.** De 2 a 12 artes num só mostrador, trocando quando a tela acende ou a cada minuto. Cada arte leva os números, as cores e os indicadores dela.
- **Sem conta e sem servidor.** O celular monta, assina e confere o mostrador, e manda direto para o relógio.
- **Registro para diagnóstico.** O app guarda o que fez e o que deu errado, no celular e no relógio. Fica nos aparelhos e só sai se você exportar ou compartilhar.
- **Atualização pelo próprio app.** Ao abrir, o app pergunta ao GitHub qual é a última versão e avisa se for mais nova. Ele mesmo baixa e abre a instalação; você só confirma. Nenhuma arte ou dado seu é enviado.

| Início | Recorte | Hora | Indicadores | Cores | Coleção |
|---|---|---|---|---|---|
| ![Tela inicial com as artes salvas](docs/imagens/inicio.jpg) | ![Escolha do que passa na frente da hora](docs/imagens/recorte.jpg) | ![Ajuste de formato, fonte e tamanho dos números](docs/imagens/hora.jpg) | ![Lista de indicadores e seus lugares](docs/imagens/indicadores.jpg) | ![Cores da hora e dos indicadores](docs/imagens/cores.jpg) | ![Escolha das artes de uma coleção](docs/imagens/colecao.jpg) |

<details><summary>Os 18 indicadores</summary>

| Grupo | Indicadores |
|---|---|
| Saúde | Passos, meta de passos, batimentos |
| Clima | Chance de chuva, índice UV, temperatura, máxima e mínima, previsão das próximas horas, previsão dos próximos dias |
| Data e hora | Data com o tempo, data, segundos, fase da lua, hora em Tóquio, em Pequim e em Dubai |
| Relógio | Bateria do relógio, notificações |

</details>

## Aparelhos testados

Só entra aqui o que foi mesmo testado.

| Aparelho | Sistema | Versão do Molda | O que foi testado |
|---|---|---|---|
| **Galaxy Watch 9** (SM-L345F), relógio real | Wear OS, API 37 | 2.10 | Atualizar o app direto pelo celular, receber mostradores (trocar de arte ao acender a tela: 2.2) |
| **Galaxy S26 Ultra**, celular real | Android 17, API 37 | 2.10 | Atualizar o app mantendo as artes, atualizar o app do Galaxy Watch 9 e enviar mostradores para ele |
| Relógio emulado, redondo, 480 × 480 | Wear OS 7, API 37 | 2.2 | Parear por código e atualizar o app pelo celular, instalar um mostrador, listar os indicadores do relógio |
| Relógio emulado, redondo, 480 × 480 | Wear OS 7, API 37 | 2.9 | Troca de arte ao acender a tela, com 12 artes, idas ao menu e tela escurecida (indicadores em todos os lugares: 2.0) |
| Relógio emulado, redondo, 480 × 480 | Wear OS 7, API 37 | 2.10 | O app do relógio atualizar a si mesmo, com a permissão ligada e desligada, e recusar arquivo estragado, de outro app ou mais antigo |
| Relógio emulado, redondo, 480 × 480 | Wear OS 7, API 37 | 2.11 | O app do relógio passar sozinho da 2.10 para a 2.11, com a assinatura nova |
| Celular emulado, 1080 × 2340 | Android 16, API 36, com Google Play | 2.11 | Atualizar para a 2.11 e dela para a versão da Play Store, mantendo artes e coleções |
| Celular emulado, 1080 × 2340 | Android 16, API 36, com Google Play | 2.2 | Criar arte com recorte automático, abrir o editor, criar coleção, montar, assinar e conferir o mostrador |

Ainda **não** foram conferidos: o gasto de bateria de coleções grandes e relógios de outras marcas. Pelos requisitos, deve funcionar em qualquer relógio com Wear OS 6 ou mais novo. Se testar em outro aparelho, [conte como foi](https://github.com/felipe-negri/molda/issues/new) com o modelo e a versão do sistema, e ele entra na tabela.

## Instalar

Você precisa de um celular com **Android 12 ou mais novo** (64 bits) e um relógio com **Wear OS 6 ou mais novo**, já pareado com ele.

1. Baixe `molda-2.11.apk` na [página de versões](https://github.com/felipe-negri/molda/releases/latest), abra no celular e autorize a instalação.
2. Deixe celular e relógio na mesma rede Wi-Fi.
3. No relógio, abra **Configurações → Sobre o relógio → Informações de software** e toque 5 vezes em **Versão do software**.
4. Volte para **Configurações → Opções do desenvolvedor** e ligue a **Depuração por Wi-Fi**.
5. No relógio, toque em **Parear novo dispositivo**. No Molda, toque em **Conectar relógio** e digite o código de 6 números.
6. Pronto. O app do relógio vai dentro do app do celular, que o instala. Pode desligar a depuração por Wi-Fi.

**A depuração só é usada uma vez.** A partir da 2.10, as versões novas do app do relógio vão direto do celular: toque em **Atualizar o relógio** quando a tela inicial avisar. Para isso, a instalação autoriza o Molda do relógio a instalar apps, e ele só usa essa permissão para se atualizar. Se o relógio pedir confirmação, abra o Molda nele e toque em **Atualizar**.

O Google Play Protect pode avisar que não conhece o app, porque ele não vem da loja. Na primeira imagem, o celular baixa pelo Google Play o modelo que faz o recorte.

<details><summary>Instalar no relógio pelo computador</summary>

```sh
adb connect IP_DO_RELOGIO:PORTA
adb install -r molda-relogio-2.11.apk
adb shell pm grant dev.negri.mostrador com.google.wear.permission.SET_PUSHED_WATCH_FACE_AS_ACTIVE
adb shell appops set dev.negri.mostrador REQUEST_INSTALL_PACKAGES allow
```

</details>

## Usar

1. Toque em **Nova arte** e escolha uma imagem. O Molda recorta o desenho e encaixa a hora.
2. Ajuste o que quiser nas cinco ferramentas do editor.
3. Toque em **Enviar**. Na primeira vez o relógio já troca de mostrador. Se não trocar, segure a tela do relógio e escolha **Molda**.

Imagens com um assunto claro (uma pessoa, um bicho, um objeto) e um pouco de espaço em cima dão o melhor resultado.

## Limites

- O Molda usa **uma vaga** de mostrador no relógio. Cada envio substitui o anterior. Para ter várias artes, use uma coleção.
- O formato dos mostradores aceita no máximo **8** indicadores vindos de outros apps.
- Uma coleção vai até **12** artes, porque o Google recusa mostradores com mais de 100 MB de imagens abertas. Artes com números muito grandes pesam mais e podem chegar ao limite antes.
- Nas coleções que trocam **ao acender a tela**, a troca acontece quando o minuto vira com o mostrador fora da vista. Acender duas vezes no mesmo minuto mantém a arte, e a ordem pode pular. Um menu ou app aberto na virada do minuto também troca, porque o relógio não informa ao mostrador a diferença entre os dois casos. Depois de muito tempo, pode cair na mesma arte.
- O recorte automático depende do Google Play Services.
- O app está só em português.

## Como funciona

```
imagem ─► recorte (ML Kit) ─► encaixe da hora (Python) ─► mostrador ─► assinatura ─► conferência ─► relógio
```

| Pasta | O que tem |
|---|---|
| [`mostrador/`](mostrador) | O motor, em Python: encaixa a hora, desenha os números, escolhe cores e escreve o mostrador em Watch Face Format. Roda dentro do app do celular pelo Chaquopy. |
| [`app/celular/`](app/celular) | O app do celular, em Kotlin e Compose. |
| [`app/relogio/`](app/relogio) | O app do relógio: recebe o mostrador, instala com Watch Face Push e lista os indicadores disponíveis. |
| [`app/comum/`](app/comum) | O registro, igual nos dois apps. |
| [`android/`](android) | O projeto do mostrador vazio que serve de molde. O celular só troca os arquivos dentro dele. |
| [`tests/`](tests) | Os testes do motor. |

O mostrador é só dados (XML e imagens), sem código rodando no relógio. Ele é assinado com uma chave criada no próprio celular e conferido pelo validador do Google antes do envio. O app do relógio é instalado pelo protocolo ADB por Wi-Fi, e o Molda recusa qualquer aparelho que não seja um relógio. Depois disso, o app do relógio se atualiza com o arquivo que o celular manda, e o Android só aceita outro Molda com a mesma assinatura.

## Compilar

Precisa de JDK 17, Android SDK com a plataforma 37.1 e [uv](https://docs.astral.sh/uv/).

```sh
git clone https://github.com/felipe-negri/molda && cd molda
export JAVA_HOME=/caminho/do/jdk-17 ANDROID_HOME=/caminho/do/Android/Sdk
uv python install 3.13               # o Chaquopy usa o python3.13 do PATH
uv run python app/molde.py           # gera o mostrador molde
uv run pytest                        # testes do motor
cd app && ./gradlew assembleGithubRelease -PsoArm
./gradlew testGithubDebugUnitTest    # testes do app
```

O app sai em `app/celular/build/outputs/apk/github/release/`, já com o do relógio dentro. Sem `-PsoArm` ele também roda no emulador, mas fica maior. Não junte `clean` e `assembleGithubRelease` no mesmo comando: o `clean` apaga um arquivo que o Chaquopy acabou de criar.

Há duas versões do mesmo app. A `github` é a desta página. A `loja` (`bundleLojaRelease`) é para a Play Store: não se atualiza sozinha nem instala nada no relógio, porque a loja faz isso. Ela só sai assinada se a propriedade `moldaChave` do Gradle apontar para um arquivo com `arquivo` e `senha` da chave.

Os dois apps precisam da mesma assinatura, e o build usa a chave de depuração da sua máquina. As versões desta página saem do [`app/entrega.sh`](app/entrega.sh), que assina com a chave antiga e a nova: assim elas atualizam quem já usa o Molda, e a versão da Play Store pode ser instalada por cima. Um app compilado por você não atualiza o que foi baixado daqui: é preciso desinstalar antes, e isso apaga as artes salvas.

## Contribuir

Relatos de teste em outros relógios são o que mais ajuda agora. Para problemas, abra uma [issue](https://github.com/felipe-negri/molda/issues) com o registro e, se possível, a imagem usada. O registro fica no fim da tela inicial, em **Ver o registro → Exportar**. Ele já diz o modelo dos aparelhos e pode ter o endereço deles na sua rede: confira antes de anexar.

## Privacidade

As imagens são tratadas no próprio celular e só vão para o seu relógio. Veja a [política de privacidade](PRIVACIDADE.md).

## Licença e créditos

O código está sob a [licença MIT](LICENSE). As fontes têm licença própria, em [`licencas/`](licencas):

- **Figtree** (textos do app) e **Fira Sans Compressed** (textos do mostrador): SIL Open Font License 1.1.
- **Material Symbols** (ícones): Apache 2.0.

O app usa, entre outros, [Chaquopy](https://chaquo.com/chaquopy/), NumPy, Pillow, Kadb, ML Kit, apksig e o validador de mostradores do Google, cada um com a sua licença.

As obras do vídeo e das telas estão em domínio público, via Wikimedia Commons: [Moça com brinco de pérola](https://commons.wikimedia.org/wiki/File:1665_Girl_with_a_Pearl_Earring.jpg) (Vermeer), [Lebre jovem](https://commons.wikimedia.org/wiki/File:Albrecht_D%C3%BCrer_-_Hare,_1502_-_Google_Art_Project.jpg) (Dürer), [A grande onda de Kanagawa](https://commons.wikimedia.org/wiki/File:Tsunami_by_hokusai_19th_century.jpg) (Hokusai), [Flamingo-americano](https://commons.wikimedia.org/wiki/File:431_American_Flamingo.jpg) (Audubon), [Cavalo azul I](https://commons.wikimedia.org/wiki/File:Marc,_Franz_-_Blue_Horse_I_-_Google_Art_Project.jpg) (Franz Marc), [A noite estrelada](https://commons.wikimedia.org/wiki/File:Van_Gogh_-_Starry_Night_-_Google_Art_Project.jpg) e [Autorretrato](https://commons.wikimedia.org/wiki/File:Vincent_van_Gogh_-_Self-Portrait_-_Google_Art_Project_%28454045%29.jpg) (Van Gogh).

Projeto independente, sem ligação com a Samsung nem com o Google. Galaxy Watch, Wear OS e Android são marcas dos seus donos.
