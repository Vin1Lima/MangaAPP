# MangaAPP

Leitor de mangá para Android 8 ou mais novo, em português, baseado no [Mihon](https://github.com/mihonapp/mihon), o sucessor do Tachiyomi.

<p>
  <a href="https://github.com/Vin1Lima/MangaAPP/releases/download/v1.7.0/MangaAPP-1.7.0.apk"><img src="docs/botoes/android.svg" width="260" height="72" alt="Baixar para Android"></a>
</p>

Toque no botão pelo celular, abra o arquivo baixado e permita a instalação. As outras versões ficam em [Releases](https://github.com/Vin1Lima/MangaAPP/releases).

- Aba Mangás: catálogo com as capas, em ordem de popularidade ou de nota, com o ranking do MyAnimeList, do AniList, do Kitsu ou de todos juntos, e filtros de gênero, tipo e estado
- Capítulos de todas as fontes numa lista só: ao abrir um, o app escolhe a melhor fonte e tenta outra se ela falhar, sem precisar salvar o mangá
- Aba Yaoi, com o mesmo catálogo só de Boys Love e pesquisa própria: vem desligada e aparece ao ativar em Mais > Configurações > Aparência. Os +18 são uma opção à parte, também desligada
- Pesquisa por mangá: cada obra aparece uma vez, com as fontes onde dá para ler, uma nota de 0 a 10 e a melhor em destaque
- MangaDex embutido, em português (Brasil) e inglês (ative o inglês em Mais > Fontes e extensões > Filtrar)
- MANGA Plus em português: o catálogo aparece no app e os capítulos abrem no leitor oficial do site
- NamiComi em português: quadrinhos publicados pelos próprios criadores, também lidos no site oficial
- Biblioteca com categorias, histórico e contador de capítulos não lidos
- Leitor nas duas direções e em rolagem contínua, que abre sozinha em manhwa, manhua e webtoon
- Downloads para ler sem internet e arquivos locais (CBZ, ZIP, EPUB)
- Backup e restauração
- Atualização pelo próprio app
- Aceita extensões do Tachiyomi e do Mihon, com um botão que instala de uma vez as fontes em português (sem as +18)

## Compilar
Requer JDK 17 ou mais novo e o Android SDK (`ANDROID_HOME`).

```powershell
.\gradlew.bat :app:assembleRelease
```

Os APKs ficam em `app/build/outputs/apk/release`. Um APK compilado assim usa a chave de depuração do computador e não atualiza o app baixado das releases, que tem outra chave.

Testes das fontes embutidas:

```powershell
.\gradlew.bat :app:testDebugUnitTest --tests "mangaapp.*"
```

## Atualizações
O app procura versões novas nas releases deste repositório quando abre e a cada 4 horas. Se houver uma, mostra a tela **Nova versão disponível!** com **Atualizar agora** e **Agora não**. Ele baixa a versão nova e o Android pede para confirmar a instalação. Em **Mais > Sobre** fica o botão **Procurar por atualizações**.

Para publicar uma versão:

1. Em `app/build.gradle.kts`, aumente `versionName` (por exemplo, `1.0.1`) e `versionCode` (sempre maior que o anterior).
2. Em `CHANGELOG.md`, escreva o que mudou embaixo de um título com o número da versão (`## 1.0.1`).
3. No botão do topo deste README, troque a versão nos dois pontos do endereço.
4. Envie a mudança e depois uma tag com o mesmo número:

```powershell
git tag v1.0.1
git push origin main v1.0.1
```

O GitHub testa, compila, assina e publica a release (`.github/workflows/release.yml`). Ele precisa de quatro segredos no repositório: `ANDROID_KEYSTORE_BASE64`, `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS` e `ANDROID_KEY_PASSWORD`.

Guarde uma cópia da chave e da senha fora do computador. Sem elas, não dá mais para atualizar o app de quem já o instalou.

## Onde fica cada coisa
- `app/src/main/java/mangaapp/discover`: abas Mangás e Yaoi (os serviços, as ordens e os gêneros ficam em `Catalogue.kt`)
- `app/src/main/java/mangaapp/search`: pesquisa por mangá e nota das fontes (os pesos ficam em `SourceRating.kt`), lista única de capítulos (`WorkChapters.kt`) e escolha da fonte ao abrir (`ChapterOpener.kt`)
- `app/src/main/java/mangaapp/source/mangadex`: fonte MangaDex
- `app/src/main/java/mangaapp/source/mangaplus`: fonte MANGA Plus
- `app/src/main/java/mangaapp/source/namicomi`: fonte NamiComi
- `app/src/main/java/mangaapp/source/officialsite`: parte comum das fontes lidas no site oficial
- `app/src/main/java/mangaapp/extension`: instalador das fontes em português (a lista fica em `ExtensionPack.kt`)
- `app/src/main/java/eu/kanade/presentation/theme/colorscheme/TachiyomiColorScheme.kt`: cores do tema padrão
- `docs/superpowers/specs`: decisões do projeto

## Regras do MangaDex
O app credita o MangaDex e os grupos de tradução. As regras do site proíbem anúncios e cobrança em apps que usam a API.

## MANGA Plus
A lista de obras e capítulos vem da API do MangaDex, e a leitura acontece no site oficial, dentro do app. Por isso não há download nem leitura sem internet, e abrir um capítulo já o marca como lido.

O site mantém abertos os 3 primeiros capítulos e, nas séries em andamento, também os 3 últimos. O app mostra só esses. As obras liberadas do começo ao fim ficam na lista `FULLY_OPEN` de `MangaPlusParser.kt`, que precisa ser atualizada à mão.

## NamiComi
Funciona como o MANGA Plus: lista do MangaDex, leitura no site, sem download. Os termos da NamiComi proíbem consultas automáticas ao site, então o app não usa a API dela e só mostra as obras que o MangaDex lista.

## Contas do MyAnimeList, AniList e outros
O login usa os cadastros do Mihon nesses serviços. Se o Mihon também estiver instalado, escolha o MangaAPP quando o Android perguntar qual app abrir.

## Licença
Apache 2.0, como o Mihon. Veja `LICENSE` e `NOTICE`.
