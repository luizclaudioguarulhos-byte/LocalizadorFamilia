# Localizador Família (Android)

App Android de localização da família no estilo do Life360: os membros
de um círculo se veem no mapa em tempo real, com avisos de chegada e
saída de lugares e botão de SOS.

O app abre uma página local (WebView) que fala com o Firebase do Luiz
(mesmo projeto do VeloRota). Não usa Google Sign-In — usa login
**anônimo** — por isso não precisa registrar SHA-1 no Firebase.

## O que o app faz

- Criar um círculo da família (gera um código de 6 letras/números) ou
  entrar num círculo com o código. Cada celular entra com o seu nome.
- Mapa com os membros do círculo em tempo real (pinos coloridos com a
  inicial do nome), bateria de cada um e hora da última atualização.
- Lugares (Casa, Escola, Trabalho...): marque no mapa ou busque o
  endereço, com raio de 100/200/500 m. Quando alguém chega ou sai, o
  app grava um alerta e mostra no feed de Alertas.
- Trilha: linha no mapa com o caminho de cada membro.
- SOS: grava um alerta de SOS com a localização e abre o SMS pronto
  para o contato de emergência cadastrado em Ajustes.
- Parar de compartilhar / Sair do círculo (a localização só é vista
  por quem está no mesmo círculo).
- Serviço em 2º plano com notificação "Compartilhando localização com
  a família", para a localização continuar atualizando com o app
  fechado (precisa permitir a localização "o tempo todo").

## ANTES DE USAR — passos no console do Firebase (obrigatório)

Projeto: **gen-lang-client-0587340261** (o mesmo do VeloRota).

1. Abra o [console do Firebase](https://console.firebase.google.com),
   escolha o projeto `gen-lang-client-0587340261`.
2. **Authentication → Sign-in method → ative "Anônimo"** (Anonymous).
   Sem isso o app mostra a tela "Não foi possível conectar".
3. **Cloud Firestore → Criar banco de dados**.
   - O projeto usa o banco de nome
     `ai-studio-android-velorota-0bfca220-2a69-44f5-8630-b068d7fd30da`
     (ver `firebase.json` do VeloRota). Se o console criar um banco
     chamado "(default)", altere a constante `FIRESTORE_DB_ID` no
     arquivo `app/src/main/assets/index.html` para `"(default)"` e
     gere o APK de novo.
   - Escolha o modo de produção (as regras abaixo controlam o acesso).
4. **Cloud Firestore → Regras → cole o conteúdo de `firestore.rules`**
   deste projeto e publique. As regras só deixam ler/escrever quem é
   membro do círculo.
5. Pronto. Não é preciso registrar SHA-1 nem criar credencial nova.

## Como gerar o APK (GitHub Actions)

1. No GitHub, crie um repositório novo chamado **LocalizadorFamilia**
   (conta: `luizclaudioguarulhos-byte`).
2. Envie **todos os arquivos deste projeto** para o repositório (pela
   página do GitHub: *Add file → Upload files*), mantendo as pastas
   como estão. Importante: não esquecer a pasta `.github/workflows/`
   nem a pasta `gradle/`.
3. Abra a aba **Actions** do repositório. O workflow **Build APK** roda
   automaticamente após o envio (ou toque em *Run workflow*).
4. Quando terminar (sinal verde), abra a execução, baixe o artefato
   **localizador-familia-debug** e extraia o `app-debug.apk`.
5. Envie o APK para o celular e instale. Na primeira instalação o
   Android pode pedir para permitir a instalação a partir do
   navegador/gerenciador de arquivos.

## Como a família usa

1. Cada pessoa instala o APK no seu celular.
2. Uma pessoa abre o app, digita o nome e toca em **"Criar um círculo
   da família"**. O app mostra o código do círculo (ex.: K7M2Q9).
3. As outras pessoas abrem o app, digitam o nome, colocam o código e
   tocam em **"Entrar no círculo"**.
4. Cada um permite a localização: **"Permitir o tempo todo"** para a
   localização continuar com o app fechado. Sem isso, a pessoa só
   aparece no mapa enquanto o app está aberto.
5. Para avisar de chegada/saída, alguém do círculo adiciona os lugares
   em **Lugares → Adicionar lugar**.

## Detalhes técnicos

- Pacote: `com.luiz.localizadorfamilia`
- Nome do app: Localizador Família
- Linguagem: Kotlin, app de tela única (WebView) carregando
  `assets/index.html`; serviço em 2º plano (`LocationService`) com
  GPS + rede, a cada 15 s ou 10 m.
- minSdk 24 (Android 7.0) · targetSdk 34 · Java 17
- Permissões: INTERNET, ACCESS_FINE_LOCATION, ACCESS_COARSE_LOCATION,
  ACCESS_BACKGROUND_LOCATION, FOREGROUND_SERVICE, POST_NOTIFICATIONS
- Backend: Firebase JS SDK v10 (compat, local em `assets/`) — Auth
  anônima + Cloud Firestore. Mapa: Leaflet 1.9.4 local + OpenStreetMap.
  Busca de endereços: Nominatim (OpenStreetMap).
- Build: Gradle 8.5 + Android Gradle Plugin 8.2.2 (wrapper incluído)
- O workflow usa o Android SDK **pré-instalado no runner** do GitHub
  Actions; não usa `android-actions/setup-android` com o pacote
  `tools` (obsoleto).
- **Tema: `Theme.AppCompat.Light.NoActionBar`** — a Activity estende
  AppCompatActivity, e um tema de plataforma faz o app fechar ao
  abrir (foi o defeito da primeira versão do Planejador de Rotas).
- A chave de API do Firebase embutida no `index.html` é a chave web
  pública do projeto (a mesma do `google-services.json` do VeloRota);
  o acesso aos dados é controlado pelas regras do Firestore, não
  pela chave.
