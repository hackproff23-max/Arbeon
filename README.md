# Chrome+

Navegador Android baseado em WebView. Nome anterior do projeto: Arbeon.

- Nome do aplicativo: Chrome+
- Application ID Android: `org.chromeplus`
- Namespace interno: `com.arbeon.browser`
- Tela inicial com busca do Google
- Guias no topo (abrir, trocar, fechar)
- Barra de endereço (aceita URL ou texto para pesquisar no Google)
- Favoritos e histórico
- Configurações, permissões e gerenciador de downloads

## Compilar pelo GitHub

Todo push na branch `main` executa o workflow **Build APK**.
O APK fica em **Actions → Artifacts** ou nas Releases, conforme o workflow.

## Enviar pelo Termux

```bash
pkg install git unzip
git clone https://github.com/hackproff23-max/Arbeon.git
cd Arbeon
bash gitpush --install
gitpush "Renomear aplicativo para Chrome+"
```
