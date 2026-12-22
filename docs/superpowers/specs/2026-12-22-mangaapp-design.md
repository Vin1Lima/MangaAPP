# MangaAPP: design e plano

## Objetivo
App Android em português para ler mangá, no estilo do Tachiyomi, pronto para usar logo após instalar.

## Caminhos considerados
| Caminho | Prós | Contras |
|---|---|---|
| App próprio em Kotlin | código pequeno e todo nosso | sem extensões do Tachiyomi, tudo do zero |
| **Adaptar o Mihon (escolhido)** | completo, maduro, aceita extensões | código grande, herdado |
| React + Capacitor | stack já conhecida | fraco com imagens grandes e downloads |

Base: Mihon v0.21.3, licença Apache 2.0.

## O que muda em relação ao Mihon
1. **Identidade:** nome "MangaAPP", identificador `com.vin1lima.mangaapp`, ícone e tema próprios. Tema escuro por padrão.
2. **Fonte MangaDex embutida** (pt-BR e inglês). O Mihon não traz nenhuma fonte online.
3. **Desligados:** telemetria/Firebase e pedidos de doação do Mihon. O atualizador aponta para as releases deste repositório.
4. **Idiomas:** fontes pt-BR ativadas por padrão. O inglês é ativado pelo usuário.
5. **Créditos:** a tela Sobre aponta para o Mihon e o MangaDex. `LICENSE` e `NOTICE` são mantidos.

## Fonte MangaDex
- Mesmo ID e mesmos formatos de URL da extensão MangaDex. Se a extensão for instalada, ela assume o lugar da fonte embutida e a biblioteca continua válida.
- Regras do site: User-Agent próprio, até 4 pedidos por segundo, crédito aos grupos de tradução, sem anúncios nem cobrança.
- O servidor de imagens expira em cerca de 15 min. `Page.imageUrl` guarda só uma chave estável, e o endereço real é obtido na hora do pedido e renovado após 10 min ou em caso de falha.
- Falhas e sucessos de servidores voluntários são reportados, como a documentação pede.
- Capítulos que só existem em sites externos não aparecem na lista.
- Conteúdo pornográfico não é oferecido. O erótico fica desligado e é opcional no filtro.

## Fora desta versão
iPhone, loja de aplicativos e repositórios de extensões pré-configurados.

## Ordem de execução
1. Compilar o Mihon original.
2. Testes da fonte MangaDex, depois o código.
3. Identidade, desligamentos e padrões.
4. Testes, APK de release e conferência no emulador.
