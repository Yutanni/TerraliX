# TerraliX

Plugin de terrenos, proteção, teleporte e administração para servidores de Survival.

[English](README.md) · **Português**

**Estado:** versão 1.8.0, para Spigot e Paper da 1.8 à 26.3, com todas as fases da especificação, a imobiliária, regras por terreno, mapa no navegador, chat e cofre do terreno, em português ou em inglês.

- [docs/COMANDOS.md](docs/COMANDOS.md): comandos, permissões, placas, placeholders e como mudar os menus.
- [docs/COMMANDS.md](docs/COMMANDS.md): a mesma lista em inglês.
- [docs/ARQUITETURA.md](docs/ARQUITETURA.md): como o plugin é construído, decisões e onde cada classe fica ([em inglês](docs/ARCHITECTURE.md)).

## Baixar

**[Baixar o TerraliX-1.8.0.jar](https://github.com/Yutanni/TerraliX/raw/main/download/TerraliX-1.8.0.jar)**, pronto para usar, sem compilar.

## Requisitos

- Servidor Spigot ou Paper, da 1.8 à 26.3. O mesmo jar serve em todos.
- O Java que o seu servidor já usa, a partir do Java 8. Para compilar, Java 25.
- Internet na primeira vez que o servidor liga, se ele for antigo: veja [Versões antigas](#versões-antigas).
- Opcionais: Vault com um plugin de economia, PlaceholderAPI 2.12.3 ou mais novo, CoreProtect, squaremap ou BlueMap,
  Geyser com Floodgate

## Compilar

No Windows, use `gradlew.bat` no lugar de `./gradlew`.

```
./gradlew build       # compila, testa e gera build/libs/TerraliX-1.8.0.jar
./gradlew runServer   # baixa um Paper 26.3 e o inicia com o plugin, na pasta run/
```

O `build` baixa a API do Spigot e a do Paper. Na primeira vez, o `runServer` para e pede para aceitar o EULA em `run/eula.txt`.

## Instalar

Copie o jar para a pasta `plugins` e reinicie o servidor. Não use `/reload`.

O plugin cria em `plugins/TerraliX`:

| Arquivo | Conteúdo |
|---|---|
| `config.yml` | O que cada parte do plugin faz, os limites, prazos e preços. Cada módulo pode ser desligado. |
| `messages.yml` | Todos os textos mostrados aos jogadores |
| `menus.yml` | Títulos, ícones, textos e posições dos menus |
| `terralix.db` | Banco de dados |
| `backups/` | Cópias do banco |

## Versões antigas

O plugin usa o que a versão do servidor tem. O que muda:

| Servidor | Diferença |
|---|---|
| SQLite do servidor anterior ao 3.35 | O plugin baixa um mais novo (14 MB) do Maven Central para `plugins/TerraliX/bibliotecas`, uma vez só, e confere o arquivo. Sem internet, ele não inicia, e o console diz qual arquivo baixar e onde colocar. |
| Antes da 1.20.2 | Os limites do terreno aparecem como blocos que só você vê, sem o brilho através das paredes. |
| Da 1.12 à 1.16 | A cabeça de um jogador aparece sem o rosto na primeira vez que o menu é aberto. |
| Antes da 1.16 | Os textos usam a cor mais próxima entre as 16 do jogo. |
| Antes da 1.14.2 | Os livros, como o contrato de compra, aparecem no chat. |
| Antes da 1.13 | Um item do `menus.yml` que não existe na versão é trocado por um parecido, e os nomes dos itens do jogo ficam em inglês. |

Ao levar um servidor da 1.12 ou anterior para a 1.13 ou mais nova, os terrenos continuam. Só os blocos registrados antes da
mudança não podem ser desfeitos com o rollback, porque o jogo trocou o nome deles.

## Servidor em inglês

No `config.yml`, troque `idioma: pt` por `idioma: en` e reinicie o servidor. Mensagens, menus, comentários do
`config.yml`, avisos do console e nomes dos comandos passam para o inglês: `/terreno criar` vira `/claim create`. O que
você tiver mudado nos textos continua como está.

As chaves dos arquivos, as permissões e os placeholders continuam em português, para a mesma configuração servir nos
dois idiomas. Os comandos em português também continuam funcionando.

## Criar um terreno

1. Use `/proteger` para receber a Pá de Proteção. Qualquer pá de ouro também serve.
2. Clique com o botão direito em um canto. Ele vira um bloco de diamante brilhante.
3. Clique com o botão direito no canto oposto. O terreno é criado na hora.

Trocar de item no meio cancela a seleção. Para escolher o nome antes, use `/terreno criar Nome`.

## Chamar amigos

Dentro do terreno, use `/trust Nome` para convidar alguém como Construtor. A pessoa precisa aceitar. Para
outro cargo, use `/terreno membro adicionar Nome membro`. Para tirar, use `/untrust Nome`.

Com `/terreno quem`, você vê todo mundo que tem acesso, por cargo. Passe o mouse em um cargo para ver o que ele pode.

## Escolher o que pode acontecer

Use `/terreno regras` e clique no que quiser mudar: PvP, monstros, animais, explosões, fogo, criaturas, plantas,
folhas, gelo, fome, dano de queda, pérolas de visitantes e o mapa do navegador. A partir do nível Cidade,
`/terreno voar` deixa quem faz parte do terreno voar nele.

## Conseguir mais blocos

Cada jogador tem um saldo de blocos para somar nos terrenos dele. `/terreno saldo` mostra de onde os blocos vieram e
quantos sobram. Eles vêm de jogar, da loja (`/terreno comprar blocos`) ou da administração
(`/terreno admin saldo Nome 1000`). Os números ficam na seção `saldo` do `config.yml`. Para não ter esse limite, use
`modulos.saldo: false`.

## Mostrar os terrenos no navegador

Instale o [squaremap](https://modrinth.com/plugin/squaremap) ou o [BlueMap](https://modrinth.com/plugin/bluemap) e
reinicie. Os terrenos aparecem com a cor deles, e os que estão à venda ficam em uma camada separada, com o preço. A
seção `mapa` do `config.yml` escolhe o que aparece, e cada dono pode esconder o seu com `/terreno regras mapa nao`.
O Dynmap não funciona no Minecraft 26.3.

## Conversar e juntar dinheiro

`/terreno chat` faz o que você escreve ir só para quem faz parte do terreno, até usar o comando de novo. Para uma
mensagem só, use `/terreno chat Oi, gente`.

`/terreno cofre` mostra o dinheiro que os membros guardaram juntos. Todos depositam com
`/terreno cofre depositar 500`, e só o dono e os administradores do terreno retiram. O cargo que retira muda em
`economia.cofre`, no `config.yml`.

## Trazer os terrenos do GriefPrevention

1. Com o servidor ligado e a pasta `plugins/GriefPreventionData` no lugar, use
   `/terreno admin importar griefprevention`. Ele mostra o que vem e o que fica de fora, sem mudar nada.
2. Clique em Importar. O plugin faz um backup e traz os terrenos, as permissões de cada pessoa e os blocos.
3. Desligue o servidor, tire o GriefPrevention da pasta `plugins` e ligue de novo.

Dá para repetir: o que já veio não vem outra vez. Se o GriefPrevention guarda os dados em MySQL, a importação não serve.

## Jogadores de celular e console

Com o [Geyser](https://geysermc.org) e o Floodgate instalados, quem joga pelo Bedrock usa o TerraliX sem configurar
nada. O plugin mostra os comandos por extenso no chat e troca os cliques especiais dos menus por perguntas.

## Separar uma parte do terreno

1. Dentro do terreno, use `/terreno sub criar Loja` e clique com a pá em dois cantos.
2. Entre no subterreno e use `/terreno sub restrito sim`. Só você e os administradores continuam com acesso.
3. Libere quem vai usar com `/terreno sub autorizar Nome`.

Para andares, limite a altura do primeiro com `/terreno sub altura base 70` antes de criar o de cima.

## Alugar uma parte do terreno

1. Crie um subterreno e deixe vazios os baús que houver nele.
2. Se quiser, escolha o que o inquilino pode fazer com `/terreno aluguel permissao animais nao`, e escreva regras
   com `/terreno aluguel regras Sem barulho`.
3. Use `/terreno aluguel oferecer 500 semanal` para oferecer a todos, ou `/terreno aluguel propor Nome 500 semanal`
   para uma pessoa só. Depois do prazo dá para dizer quantas cobranças o contrato tem e a caução:
   `/terreno aluguel oferecer 500 semanal 4 1000`.

O plugin cobra sozinho em cada vencimento. Enquanto houver contrato, nem o dono nem os administradores do terreno
constroem, quebram ou abrem baús ali. O [docs/COMANDOS.md](docs/COMANDOS.md#aluguel) explica o contrato inteiro.

## Vender um terreno

1. Dentro do terreno, use `/terreno imobiliaria vender 5000`. Ele fica à venda na hora.
2. Complete o anúncio com `titulo`, `descricao` e `categoria`, e marque de onde se vê melhor com
   `/terreno imobiliaria ponto`.
3. Para vender a quem der mais, use `/terreno imobiliaria leilao criar 1000 1d`. Para receber em partes, use
   `/terreno imobiliaria parcelar 30 4 7`: 30% de entrada e 4 parcelas, uma a cada 7 dias.

Quem compra recebe o terreno e as construções. O dono antigo e os membros perdem o acesso, então tire suas coisas dos
baús antes. O [docs/COMANDOS.md](docs/COMANDOS.md#imobiliária) explica propostas, leilões e parcelas. Para
desligar tudo, use `modulos.imobiliaria: false` no `config.yml`.

## Usar os menus

`/terreno` abre o menu principal. Dele se chega aos terrenos, membros, permissões, homes, teleportes, visitas,
aluguéis, imobiliária, correio e configurações. A administração aparece só para quem tem a permissão.

## Atualizar

Troque o jar e reinicie. Se `config.yml`, `messages.yml` ou `menus.yml` forem de uma versão antiga, o plugin os
atualiza, mantém o que você mudou e guarda o arquivo anterior ao lado, com `-antigo-` no nome.

## Restaurar um backup

1. Pare o servidor.
2. Mova `terralix.db`, `terralix.db-wal` e `terralix.db-shm` para outra pasta. Os dois últimos
   podem não existir.
3. Copie o arquivo escolhido de `backups/` para `terralix.db`.
4. Inicie o servidor.

## Licença

Copyright (C) 2026 Yutanni

O TerraliX é um software livre, distribuído sob a [GNU General Public License v3.0](LICENSE). Você pode usar, mudar e
compartilhar. Se distribuir uma cópia, mudada ou não, mantenha a mesma licença e deixe o código-fonte disponível.

O jar inclui o [Adventure](https://github.com/PaperMC/adventure), da KyoriPowered, sob a licença MIT. O texto dela está em
`META-INF/licenses/adventure.txt`.
