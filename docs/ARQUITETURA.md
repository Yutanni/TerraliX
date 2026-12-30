# TerraliX: arquitetura técnica

Este documento define como o TerraliX é construído. Os requisitos vêm da especificação do
projeto. Quando algo aqui mudar, atualize este arquivo e a versão em inglês, [ARCHITECTURE.md](ARCHITECTURE.md), junto com o código.

## 1. Situação atual

As sete fases e os extras da especificação estão prontos. Depois vieram a imobiliária (1.2.0) e, na
1.4.0, as regras por terreno, o saldo de blocos, o voo, o tutorial e o mapa no navegador. A 1.5.0 trouxe o chat e o
cofre de cada terreno, a importação do GriefPrevention e o suporte a quem joga pelo celular ou console, e a 1.6.0, o
plugin inteiro em inglês. A 1.6.1 só reforça o que já existia: nada guardado é entregue duas vezes, nem quando o
servidor cai no meio. A 1.7.0 roda também em servidores Spigot, com o mesmo jar, e a 1.8.0 em versões do jogo desde a 1.8. A lista de comandos, permissões e placeholders está em [COMANDOS.md](COMANDOS.md) e,
em inglês, em [COMMANDS.md](COMMANDS.md).

O visual foi conferido em um cliente de verdade na 1.1.1, na 1.5.0 e, no Spigot, na 1.7.0. Os testes em servidor usam jogadores
simulados, que confirmam os itens, textos e cliques, mas não mostram como eles aparecem na tela.

## 2. Versões escolhidas

| Item | Escolha | Motivo |
|---|---|---|
| Spigot API | `26.3-R0.1` | É a parte que o Paper também tem. O plugin inteiro é escrito com ela. |
| Paper API | `26.3.build.258-stable` | Só para o que o Paper faz melhor. Versão estável; a 26.4.1 ainda está em alfa. |
| Java | código em 25, jar em 8 | O JvmDowngrader 2.0.1 converte o jar pronto, então o mesmo arquivo roda do Java 8 ao 25. |
| Build | Gradle 9.9.4 com Kotlin DSL | É o formato da documentação do Paper e permite subir um servidor de teste com `runServer`. |
| SQLite | 3.35 ou mais novo | Já vem nos servidores novos. Nos antigos, `SqliteDriver` baixa o driver 3.49.1.0 e confere o SHA-256. |
| Comandos | Brigadier 1.3.11, dentro do jar | Só existe no servidor a partir da 1.13. Vai com o nome original: onde o servidor tem o dele, vale o dele. |
| Textos | Adventure 5.2.0, dentro do jar | O Spigot não traz. Vai com outro nome de pacote, para nenhum outro plugin o encontrar. |
| Testes | JUnit 6 e MockBukkit 4.134.1 | O MockBukkit simula o servidor na mesma versão 26.3. |

**Compatibilidade:** Spigot e Paper, da 1.8 à 26.3, com um jar só. Não usamos classes internas do servidor (NMS), menos na
barra acima do inventário na 1.8, que não está na API. O código é compilado contra a 26.3, e o
compilador não avisa quando algo não existe em um servidor antigo. Por isso, ao usar uma API nova, confira em que versão
ela surgiu e siga "Versões antigas", na seção 3.

**Folia:** fora do escopo. O plugin não declara suporte, e o Folia recusa plugins que não declaram.

**Dependências:** nenhuma é obrigatória. Vault, PlaceholderAPI, CoreProtect, squaremap e BlueMap são opcionais. O LuckPerms funciona sem
código extra, porque o plugin consulta as permissões pela API do servidor.

| Plugin | Testado com | Sem ele |
|---|---|---|
| Vault e um plugin de economia | Vault 1.7.3 e uma economia de teste | O que tem preço é recusado, com um aviso. O que custa 0 funciona. Com `modulos.economia: false`, a loja some e os preços do `config.yml` viram 0. |
| PlaceholderAPI | 2.12.3. A 2.11.6 não inicia no 26.3. | Os placeholders não existem. |
| CoreProtect | 25.0 | O registro e o rollback do TerraliX funcionam do mesmo jeito. |
| squaremap ou BlueMap | squaremap 1.4.4 e BlueMap 5.31 | Os terrenos não aparecem em um mapa no navegador. O resto não muda. |

O Dynmap ficou de fora: a versão mais nova dele, em dezembro de 2026, é para o Minecraft 1.21.4.

## 3. Como as partes se encaixam

```mermaid
flowchart TD
    J[Jogador] --> C[commands e gui]
    J --> L[Listeners do servidor]
    L --> P[protection]
    C --> S[Serviços dos módulos]
    P --> A[permissions: quem pode?]
    A --> I[claims: qual terreno está aqui?]
    S --> I
    S --> D[storage]
    D --> B[(SQLite)]
```

Regras que mantêm os módulos independentes:

1. Comandos e menus não têm regra de jogo. Um clique em um menu executa o comando equivalente, então as
   verificações ficam em um lugar só.
2. Só `storage` e os repositórios de cada módulo conhecem SQL.
3. Um módulo usa outro só pelo serviço público dele e declara isso em `Module.dependencies()`.
4. As dependências não formam ciclo. O `ModuleManager` recusa a montagem se houver um.
5. A falha de um módulo é registrada no console e não derruba os outros.

### Responsabilidade de cada pacote

| Pacote | Responsabilidade | Depende de |
|---|---|---|
| `core` | Ligar, desligar e ordenar módulos | nada |
| `config` | Ler e validar os arquivos `.yml` | nada |
| `storage` | Conexão, transações, migrações e backups | nada |
| `utils` | Agendamento, nomes de jogadores, prazos | nada |
| `platform` | O que é diferente entre o Spigot e o Paper | nada |
| `players` | Preferências e bloqueios de cada jogador | `storage` |
| `claims` | Seleção, criação, limites, níveis, subterrenos, índice espacial | `storage` |
| `permissions` | Cargos, membros, convites e decisão de acesso | `claims` |
| `protection` | Bloquear ações não autorizadas em blocos e entidades | `claims`, `permissions` |
| `teleport` | TPA, homes, warps, back, destino seguro | `claims`, `permissions` |
| `economy` | Vault, compras, aluguel e cofre | `claims` |
| `realestate` | Imobiliária: anúncios, vendas, propostas, leilões, parcelas e visitas guiadas | `claims`, `economy`, `teleport` |
| `social` | Visitas, favoritos, avaliações, reputação, conquistas, correio, chat do terreno, portais e placas | `claims`, `teleport` |
| `admin` | Auditoria, registro de blocos, inatividade, rollback, importação e ferramentas | `claims` |
| `integration` | PlaceholderAPI, CoreProtect e os mapas no navegador | serviços |
| `commands` | Árvore de comandos e nomes das permissões | todos os serviços |
| `gui` | Menus, paginação, confirmações e perguntas no chat | todos os serviços |

Cada listener fica no pacote do módulo a que pertence, e não em um pacote `listeners` geral. Assim,
desligar o módulo desliga também os listeners dele. É a única mudança na estrutura sugerida.

### Spigot e Paper no mesmo jar

O código principal só enxerga a API do Spigot. O que muda de um servidor para o outro fica atrás da interface `Platform`:

| Onde | O que é | Compilado com |
|---|---|---|
| `src/main`, pacote `platform` | `SpigotPlatform`, com a API do Spigot, e `OldPlatform`, para antes da 1.13 | Spigot |
| `src/paper` | `PaperPlatform`, que troca só o que o Paper faz melhor | Paper |
| `src/paperText` | `PaperText`, que entrega os textos ao Paper no formato dele | Paper |

Ao ligar, `Platforms` escolhe uma das três. O Paper anterior ao 26 usa a parte do Spigot. A tarefa `pluginJar` junta tudo
em um jar só, `downgradeJar` e `shadeDowngradedApi` o convertem para o Java 8, e `./gradlew build` roda os testes duas
vezes, uma com cada parte.

O que o jogador ou a administração pode notar no Spigot:

- O teleporte espera o destino carregar. Se ninguém passou por lá, o servidor pode dar uma pequena travada.
- O servidor não avisa quando um golem de cobre escolhe um baú. O plugin olha de segundo em segundo e afasta do baú o
  golem que não pode usá-lo.
- O nome dos itens do jogo aparece em inglês nos menus, porque ali o Spigot não aceita nomes traduzidos.
- Os itens que entraram no guarda-volumes em um servidor Paper não abrem no Spigot. Nada
  se perde: volta a funcionar no Paper. Do Spigot para o Paper, tudo abre.

### Versões antigas

- `Api.has` responde se uma classe ou um método existe no servidor. Quem usa algo novo pergunta antes e tem uma alternativa.
- `Materials` traduz os nomes de blocos e itens entre as versões, com a tabela `materiais-antigos.properties`.
  `BlockLook` guarda a aparência de um bloco: `BlockData` desde a 1.13, tipo e número antes dela.
- Eventos que não existem na 1.8 ficam em `NewerEventsListener`, registrados um a um. Um `@EventHandler` com um evento
  desconhecido faz o servidor recusar a classe inteira, e a proteção dela pararia.
- Uma classe que o servidor não tem, usada em uma variável, impede a nossa classe de carregar. Esse código fica em uma classe
  interna, como `Displays` em `ClaimHighlights`.
- A cópia do Brigadier na 1.13 não tem `LongArgumentType`. Os números dos comandos são inteiros comuns.
- A marca das placas fica nela mesma desde a 1.14 e em `placas.yml` antes disso.

## 4. Threads, cache e gravação

**Thread principal:** eventos, mundo, jogadores e leitura dos caches. Só espera o
banco ao ligar, ao desligar e no reload. Nesses momentos a espera é proposital: nenhum evento roda antes
de a proteção conhecer todos os terrenos.

**Thread do banco:** uma só, com uma conexão. O SQLite aceita uma gravação por vez, então várias
conexões só criariam disputa. `Database.query` serve para leituras e `Database.transaction` para
gravações que entram inteiras ou não entram.

**Cache:** todos os terrenos, membros e permissões ficam na memória, porque a proteção consulta isso a
cada bloco quebrado. Homes, preferências e conquistas são carregadas quando o jogador entra e
descartadas quando ele sai.

**Achar o terreno de um bloco:** um índice associa cada chunk aos terrenos que o tocam. A consulta
olha só os poucos terrenos daquele chunk, então o custo não cresce com o total do servidor. O mesmo
índice detecta sobreposição. Terrenos com mais de 1.024 chunks ficam em uma lista à parte, para um
Reino gigante não ocupar memória nem travar o servidor.

**Criar um terreno sem sobreposição:**

1. A thread principal valida mundo, tamanho, quantidade e sobreposição, e reserva a área no índice.
2. A thread do banco grava em uma transação.
3. Se a gravação falhar, a reserva é desfeita e o jogador é avisado.

A reserva impede que dois jogadores peguem a mesma área enquanto a primeira gravação está em curso.

**Mudar um terreno:** cada terreno aceita uma mudança por vez. Se chegar outra antes de o banco
confirmar a primeira, a pessoa é avisada para tentar de novo. Sem isso, duas mudanças juntas
poderiam ser validadas contra um estado que já não vale.

**Queda do servidor:** o banco usa WAL com `synchronous=FULL`. Uma transação confirmada sobrevive
até a uma queda de energia. No desligamento normal, o plugin espera as gravações pendentes.

## 5. Quem pode fazer o quê

Toda verificação passa por `ClaimAccess`, que decide nesta ordem e para na primeira resposta:

1. Proprietário: permite.
2. Regra individual no subterreno.
3. Regra do cargo no subterreno.
4. Subterreno restrito: nega para quem não é administrador.
5. Regra individual no terreno.
6. Regra do cargo no terreno.
7. Padrão do cargo em `config.yml`.
8. Se a resposta for não e o bypass administrativo estiver ligado, permite e registra na auditoria.

Jogadores bloqueados não entram no terreno nem a pé.

| Permissão no comando | No banco | Padrão do Membro |
|---|---|---|
| `construir` | `BUILD` | não |
| `quebrar` | `BREAK` | não |
| `baus` | `CONTAINER` | não |
| `fornalhas` | `FURNACE` | sim |
| `animais` | `ANIMAL` | não |
| `portas` | `DOOR` | sim |
| `redstone` | `REDSTONE` | sim |
| `veiculos` | `VEHICLE` | sim |
| `colheita` | `HARVEST` | sim |
| `mecanismos` | `MECHANISM` | sim |

Por padrão, o Visitante não pode nada, e Construtor, Moderador e Administrador podem tudo.

**Quem administra o quê:**

| Cargo | Pode administrar |
|---|---|
| Dono | Tudo. Só ele promove a Administrador, sobe o nível, transfere, abandona e exclui. |
| Administrador | Convites, cargos e permissões de quem está abaixo dele, nome, descrição, tamanho e subterrenos. |
| Moderador | As permissões de visitantes, quem visita o terreno e o registro do que aconteceu. |
| Construtor e Membro | Nada. Podem ver a lista de membros. |

Ninguém além do dono dá uma permissão que ele mesmo não tem.

Alterações sem jogador (pistões, líquidos, fogo, explosões, funis, dispensers) seguem outra regra:
são bloqueadas quando cruzam o limite entre terrenos de donos diferentes ou vêm de fora. Explosões e
fogo são mais rígidos: não destroem nada dentro de um terreno, nem quando a causa é o próprio dono.
Um subterreno restrito é isolado do resto do terreno, e nada disso atravessa a borda dele.

O golem de cobre usa os baús do lugar de onde ele é: aquele em que nasceu ou para onde alguém autorizado o levou pela
guia ou em um veículo. Entrar andando em um terreno não lhe dá acesso aos baús.

**O que a proteção ainda não cobre:**

- Sinal de redstone que cruza a divisa. Um circuito encostado por fora pode acionar um mecanismo de dentro.
- Animais empurrados para fora por contato, sem barco, laço ou vara de pesca.
- Pistões e líquidos entre terrenos vizinhos do mesmo dono, que contam como um só. Quem constrói em
  um deles consegue empurrar blocos para o outro.
- O mesmo na borda de um subterreno que não é restrito. Para alugar ou emprestar, use o restrito.
- Monstros que atacam animais e aldeões. Isso continua como no jogo normal.
- Combate entre jogadores, enquanto a regra `pvp` do terreno estiver ligada, como vem de fábrica.
- Explosões, fogo e criaturas, no terreno em que o dono liberou essas regras em `/terreno regras`. Um lugar
  alugado continua protegido, seja qual for a regra.

## 6. Banco de dados

A migração `V001__esquema_inicial.sql` cria as 14 tabelas pedidas, com chaves, relações e índices.
Uma tabela extra, `schema_migrations`, guarda a versão da estrutura.

A migração `V002__gerenciamento.sql` acrescenta `claim_invites`, a marca de subterreno restrito e a
data de abandono.

A migração `V003__teleporte_e_convivio.sql` acrescenta as tabelas de homes compartilhadas, bloqueios,
avaliações, portais, ofertas e pagamentos de aluguel, correio e inatividade.

A migração `V004__contratos_de_aluguel.sql` troca `claim_rentals` por `rental_contracts`, que guarda propostas e
contratos de qualquer situação, e leva para ela os contratos existentes. Também cria `rental_guests` (quem o
inquilino autorizou), `rental_payouts` (dinheiro que falta entregar, hoje `pending_payouts`) e `rental_storage` (o guarda-volumes).

A migração `V005__imobiliaria.sql` cria as tabelas `property_*` da imobiliária e muda o nome de `rental_payouts` para
`pending_payouts`, porque a imobiliária entrega dinheiro pelo mesmo caminho. Não há `property_rentals`: o aluguel
continua nas tabelas `rental_*`, e a imobiliária só o usa. O id de um anúncio é o do terreno.
A `V006__imobiliaria_sem_corretores.sql` tira as tabelas e as colunas dos corretores e das agências.

A `V007__regras_e_saldo.sql` cria `claim_flags`, só com as regras que um dono mudou, e `block_balances`, com os
blocos que cada jogador ganhou jogando, comprou ou recebeu. Quem já tinha terrenos recebe os blocos que ocupa, até
10.000 por terreno.

A `V008__cofre_e_importacao.sql` cria `claim_vaults`, com o dinheiro de cada terreno, `claim_vault_entries`, com cada
depósito e retirada, e `imports`, com o que já veio de outro plugin, para não vir de novo.

A `V009__entregas_reservadas.sql` põe a coluna `state` em `pending_payouts` e `rental_storage`. Quem cuida dela é o
`Handover`: cada linha é reservada (`DELIVERING`) antes de o dinheiro ou o item sair, e só some depois da entrega. Se o
servidor cair nesse intervalo, não há como saber se a entrega aconteceu. A linha passa para `REVIEW`, o console avisa, e
só volta a esperar (`WAITING`) quando alguém da administração confere e usa `/terreno admin entregas <jogador>`.
Se a pessoa responde que a entrega chegou, a linha fica como `CLOSED` e não sai mais.

- **Atualização:** ao iniciar, o plugin aplica as migrações que faltam, cada uma em uma transação, e
  antes faz um backup se já houver dados.
- **Volta de versão:** um plugin antigo se recusa a abrir um banco mais novo, para não estragá-lo.
- **Regra de ouro:** uma migração publicada nunca é editada. Ajustes entram em uma nova.
- **Exclusão de terreno:** remove membros, permissões, subdivisões, visitas, favoritos e aluguéis. Os
  registros de `claim_logs` ficam, porque são o histórico.
- **`teleport_requests`:** guarda só o histórico. Pedidos em aberto duram 60 segundos e ficam na
  memória.

**MySQL:** `SqlDialect` reúne o que muda entre os bancos. Para suportar MySQL faltam uma
`MysqlDialect`, os scripts em `db/mysql`, o driver e uma opção no `config.yml`. O MySQL não desfaz
`CREATE TABLE` em transações, então as migrações dele terão um comando por versão.

## 7. Decisões sobre pontos abertos da especificação

| Ponto | Decisão |
|---|---|
| Altura do terreno | Da base ao topo do mundo. A área em blocos quadrados conta só X e Z. |
| Altura da subdivisão | Tem altura própria, para alugar andares diferentes. |
| 1.000 e 10.000 blocos | Valem para cada terreno: ele começa com até 1.000 e cresce com o nível. O nível 4 (Reino) não tem limite de área nem de membros, no lugar dos 10.000 da especificação. O módulo `saldo` limita a soma dos terrenos de cada jogador. |
| Saldo de blocos | Todos começam com 3.000 e ganham 500 por hora jogada, até 30.000. Também dá para comprar e para a administração dar. Diminuir ou apagar um terreno devolve os blocos. Terrenos sem limite de área não gastam saldo. Quem passa dele não perde nada, só não cresce. |
| Regras por terreno | São 13, e o dono ou um administrador do terreno muda. O servidor escolhe como cada uma começa e pode fixar as que ninguém muda. O PvP só acontece quando os dois jogadores estão onde ele é permitido. |
| Voar | Liberado no nível 3 (Cidade) para quem faz parte do terreno, ou em qualquer nível com `terralix.terreno.voar.livre`. Para em combate, e quem perde o voo no ar não se machuca ao cair. |
| Cofre | Todos os membros depositam, e só administradores e o dono retiram (`economia.cofre.cargo-para-retirar`). O saldo fica no banco, e a retirada confere e desconta em um passo só. Quando o terreno muda de dono, é abandonado ou apagado, o dinheiro vai para o dono que sai. |
| Chat do terreno | Vai para os membros que estão no servidor e para o console, para a administração poder conferir uma denúncia. Quem deixa de fazer parte com o chat ligado não manda a mensagem para o chat de todos por engano. |
| Importar do GriefPrevention | Lê os arquivos de `plugins/GriefPreventionData`, mostra o que vai mudar e só grava depois de confirmado, com um backup antes e tudo em uma transação. Cada pessoa continua podendo o que podia. Ficam de fora os terrenos da administração, que não têm dono, as permissões de grupos e o que está em MySQL. |
| Celular e console | O Geyser não deixa clicar em textos do chat, não tem clique direito nos menus e não mostra entidades de exibição. Para essas pessoas, o comando aparece ao lado de cada botão do chat, um item com mais de uma função abre um menu com as opções, e os limites são blocos trocados só na tela. |
| Subir de nível | Custa níveis de experiência do jogo e exige idade mínima do terreno. Cada nível também pode custar dinheiro, em `niveis.<número>.dinheiro`, e vem de graça. |
| Limites de cada nível | A especificação fixa só os do nível 1. Os outros números são sugestões e ficam no `config.yml`, onde `ilimitado` tira um limite. |
| Entrar em um terreno | Sempre por convite aceito, inclusive com `/trust`. Um convite vale 24 horas, e cada terreno tem até 5 sem resposta. |
| Transferir | O dono confirma, e quem recebe precisa estar no servidor e aceitar. O dono antigo perde o acesso; os membros ficam. |
| Reduzir | Só até onde não corta um subterreno. |
| Ferramenta | Pá de ouro, entregue por `/proteger`. O clique direito marca os cantos, e o segundo cria o terreno. O clique esquerdo é o de uma pá comum. Dá para trocar o item. |
| Destaques | Blocos brilhantes no chão (entidades de exibição), só para quem criou ou consultou. Não mudam o mundo e não são salvos. |
| Idioma | O código e os comandos originais são em português. Em inglês, cada comando ganha uma cópia com outro nome que executa o original, e os avisos do console são traduzidos na saída. As chaves dos arquivos, as permissões e os placeholders não mudam, para a mesma configuração servir nos dois idiomas. Trocar de idioma pede reinício, porque os comandos são registrados uma vez só. |
| Arquivos de versões antigas | O plugin compara com o original daquela versão (`versoes/`), leva para o arquivo novo só o que foi mudado e guarda uma cópia. |
| Nomes | Cada jogador não repete nome entre os próprios terrenos, para `/terreno visitar` saber qual é qual. |
| `deletar` e `abandonar` | `deletar` apaga na hora, com confirmação. `abandonar` libera a área, mas guarda os dados por um prazo para a administração restaurar. |
| Logs e CoreProtect | O TerraliX registra sozinho os blocos mudados dentro dos terrenos e faz o rollback deles. Quando o CoreProtect está no servidor, cada bloco que esse rollback muda é contado a ele, para o histórico dele continuar batendo com o mundo. |
| Reputação | Só recompensas cosméticas. |
| Inatividade | Avisa o dono aos 30 e aos 45 dias. Aos 60 o terreno entra em uma lista de revisão, e só um administrador o libera. Nunca é apagado sozinho. |
| Economia | Tudo o que custa dinheiro usa o Vault. Sem ele, o que tem preço é recusado com um aviso, para nada sair de graça por engano. Por padrão só a loja, o aluguel e os anúncios têm preço. |
| Aluguel | É de um subterreno. O contrato guarda as condições do dia em que foi aceito, e a cobrança é automática. Os números são opções do `config.yml`. |
| Atraso | O tempo é contado pelas revisões de um em um minuto, e não pelo relógio. Por isso o servidor desligado ou sem economia não conta como atraso. |
| Fim em atraso | Se o contrato acaba enquanto o inquilino deve, quem quer que o encerre, a caução paga o tempo usado e a multa. Sem isso, bastaria sair para não pagar. |
| Lugar alugado | O dono e os administradores do terreno só abrem portas e usam botões. Quebrar ou construir seria um jeito de chegar aos baús, com um funil, por exemplo. |
| Guarda-volumes | Leva o que está em baús, barris, funis, fornalhas, caixas de shulker, estantes, vasos, carrinhos e barcos com baú. Livro no atril, disco na jukebox, molduras e suportes de armadura ficam, porque são decoração. Os animais também ficam, com o que carregam. |
| Vender um terreno | Passa pelo `ClaimService`, que troca o dono, os membros, as regras e o anúncio em uma transação só com o dinheiro. O terreno fica privado, e os limites de quem compra valem. Se o comprador já tem um terreno com o mesmo nome, o que chega ganha um número. Um terreno com inquilinos não pode ser vendido. |
| Dinheiro de uma venda | Sai do comprador e vai para o dono, menos o imposto. O imposto sai de circulação. O que falta entregar fica no banco até o Vault aceitar. |
| Proposta | Não guarda dinheiro: ele só sai quando o outro lado aceita. Se o terreno mudar de tamanho, a proposta não vale mais. |
| Leilão | O lance máximo fica guardado e volta quando alguém passa dele. Até o fim o terreno não muda de tamanho nem de dono. O dono só cancela enquanto não há lances; a administração, sempre. |
| Parcelas | O terreno muda de dono na entrada e serve de garantia. Sem pagar dentro da tolerância, ele volta para quem vendeu, que fica com o que recebeu. Os itens dos baús vão para o guarda-volumes do comprador. O tempo de atraso é contado como no aluguel. |
| Corretores e agências | Existiram na 1.2.0 e saíram na 1.3.0. A `V006` apaga as tabelas deles; o backup automático de antes da mudança guarda o que havia. |
| Aviso de entrada | Quem entra no terreno de outra pessoa vê o nome dele e o do dono no meio da tela, com um som. No próprio terreno, ou ao voltar em menos de 30 segundos, o aviso aparece só acima da barra de itens. |
| Visita guiada | Leva ao terreno mesmo que ele seja privado, porque o dono o anunciou, mas não quem foi bloqueado. Só dá para abrir portas. O lugar de volta fica no banco, para o caso de a pessoa sair ou o servidor cair. |
| Venda do servidor | Um administrador anuncia um terreno próprio com `servidor sim`. O preço sai de circulação, sem um dono falso. |
| Imposto dos terrenos | Vem desligado. A dívida só impede de anunciar: nunca tira o terreno. |
| Nome no menu | O que precisa de texto é perguntado no chat, só para a pessoa, e o menu volta com o resultado. |
| Falha ao iniciar | Ninguém entra no servidor até o problema ser resolvido, para os terrenos não ficarem abertos. Dá para mudar em `protecao.bloquear-entrada-se-falhar`. |

## 8. Onde cada classe fica

Todos os caminhos partem de `src/main/java/br/com/terralix/`.

```
TerraliX
admin/
    BypassService, ClaimAdministration
admin/importer/
    ClaimImporter, ForeignClaim, GriefPreventionFiles, Trust
admin/inactivity/
    Inactivity, InactivityService
admin/log/
    AuditLog, BlockLog, BlockLogListener, BlockLogModule, LogEntry,
    LogFilter, LogKind
admin/rollback/
    RollbackService
claims/
    BalanceModule, BlockBalance, Claim, ClaimArea, ClaimColor, ClaimFlag,
    ClaimIndex, ClaimProblem, ClaimRepository, ClaimService, ClaimsModule,
    Extras, Perk, ProblemText, VisitRules
claims/flight/
    FlightService
claims/selection/
    ClaimHighlights, ProtectionTool, Selection, SelectionListener,
    SelectionService
claims/subdivision/
    Subdivision, SubdivisionRepository, SubdivisionService
commands/
    AccessCommands, AdminCommands, BackCommand, BalanceCommands,
    ChatCommands, ClaimCommands, ClaimList, CommandGroup, CommandSupport,
    DeliveryCommands,
    Confirmations, ContractBook, EstateCommands, EstateDeals, EstateDesk,
    EstateText, Filters, FlagCommands, Help, HomeCommands, ImportCommands,
    InactivityCommands, LandCommands, LogCommands, LogQuery, MemberCommands,
    Nodes, OverviewCommands, PermissionCommands, Permissions, PortalCommands,
    ProfileCommands, PromotionCommands, RentalCommands, RollbackCommands,
    ShopCommands, Subcommands, SubdivisionCommands, TerrenoCommand,
    TpaCommands, TutorialCommands, VaultCommands, VisitCommands,
    VisitingCommands, WarpCommands
commands/language/
    CommandLanguage, CommandRegistration, Dictionary
config/
    BalanceSettings, CommandNames, ConfigException, ConsoleText,
    EconomySettings, EstateSettings, FlagSettings, FlightSettings,
    InactivitySettings, Language, LogSettings, MapSettings, MenuSettings, Messages, RentalSettings, Settings,
    SocialSettings, TeleportSettings, YamlFiles, YamlReader
core/
    Context, Module, ModuleManager, ModuleState, SimpleModule
economy/
    EconomyGateway, Handover, Payments, Payouts, ServerEconomy, ShopItem, VaultEconomy
economy/rental/
    ContainerAccess, ServerContainerAccess, Rental, RentalLedger,
    RentalModule, RentalPayment, RentalRepository, RentalReview,
    RentalService, RentalStatus, RentalStorage, RentalTerms
economy/vault/
    VaultEntry, VaultService
gui/
    AdminMenus, Canvas, ClaimMenus, Click, Entry, EstateMenus, ItemRenderer,
    Look, MainMenu, MenuData, MenuService, PeopleMenus, RentalMenus, Screen,
    SocialMenus, Touch, TravelMenus, View
integration/
    BlockHistory, CoreProtectSupport, PlaceholderSupport,
    TerraliXPlaceholders
integration/map/
    BlueMapLayer, ClaimMap, MapArea, MapLayer, SquaremapLayer
permissions/
    ActionClassifier, ClaimAccess, ClaimAction, ClaimRole, PermissionRules,
    RuleSubject
permissions/invite/
    Invite, InviteNotifier, InviteRepository, InviteService, MembersModule
permissions/member/
    MemberRepository, MemberService
platform/
    BlockLook, KnownPlayers, OldPlatform, Origins, Platform, Platforms, SpigotCommand,
    SpigotPlatform, SpigotText
platform/paper/ (src/paper)
    PaperCommands, PaperPlatform
platform/paper/text/ (src/paperText)
    PaperText
players/
    BedrockPlayers, PlayerCache, PlayerSettings, PlayersModule, Preference
protection/
    BlockProtectionListener, ClaimFlagListener, ClaimGuard, DenialListener,
    EntityProtectionListener, GolemGuard, IntrusionAlerts, LoginLock, NewerEventsListener,
    ProtectionModule, WorldProtectionListener
realestate/
    Appraiser, Auction, AuctionService, Estate, EstateRepository, Financing,
    FinancingService, GuidedVisits, Listing, ListingService, Market, Plan,
    Problem, PropertyTaxes, Proposal, ProposalService, Sale, SaleService
social/activity/
    Activities, Activity
social/chat/
    ClaimChat
social/mail/
    Mail, MailModule, MailService
social/portal/
    Portal, PortalService
social/progress/
    Achievement, AchievementService, ReputationService
social/sign/
    SignMarks, SignService
social/visit/
    ClaimDirectory, ClaimStats, GuestRecord, Visit, VisitBook,
    VisitRulesService, VisitTracker, VisitTravel, VisitsModule
storage/
    Database, Migration, Migrator, Sql, SqlDialect, SqlWork, SqliteDialect,
    SqliteDriver, StorageException, Transactions
storage/backup/
    BackupModule, BackupService
teleport/
    CombatTracker, CooldownTracker, ServerWorldAccess, SafeLocationFinder,
    TeleportKind, TeleportModule, TeleportService, Trip, WorldAccess
teleport/back/
    BackService
teleport/home/
    Home, HomeRepository, HomeService, HomeTravel, HomeUse, HomesModule
teleport/tpa/
    TpaRequest, TpaService
teleport/warp/
    Warp, WarpService, WarpsModule
utils/
    Actors, Api, Box, Durations, Hands, Items, Materials, Money, Moves,
    PermissionNumbers, Place, PlayerNames, SavedPlace, Sounds, Tasks, Worlds
```

Arquivos em `src/main/resources/`:

```
plugin.yml       permissões e plugins opcionais
config.yml, messages.yml, menus.yml   os originais que o plugin copia para o servidor
en/              os mesmos arquivos em inglês, os nomes dos comandos e os avisos do console
db/sqlite/       migrações do banco, V001 a V009
versoes/         os originais de versões anteriores, para a atualização dos arquivos
```

### Como as fases foram verificadas

- **Testes automáticos:** JUnit e MockBukkit, em `src/test`. Um teste pulado derruba a compilação.
- **Carga:** `LoadTest` cria 10 mil terrenos, 50 mil membros, 100 mil visitas e 200 mil registros. Andar e quebrar
  blocos custam centésimos de milissegundo, e o reload leva menos de um segundo.
- **Servidor real:** um roteiro com jogadores simulados dentro de um Paper 26.3, com Vault, PlaceholderAPI,
  CoreProtect, squaremap e BlueMap, e o mesmo roteiro em um Spigot 26.3. Nas versões
  antigas, outro roteiro joga com um cliente externo, o mineflayer, em Spigot e Paper da 1.8 à 1.21.11. Quase toda tentativa bloqueada tem uma igual fora do terreno, para provar que o teste funciona.
  O roteiro também atualiza um servidor da 0.4.1 e reinicia o servidor para conferir o que foi salvo.

## 9. Comandos e permissões

Estão em [COMANDOS.md](COMANDOS.md) e, em inglês, em [COMMANDS.md](COMMANDS.md).

## 10. Riscos conhecidos

| Risco | Como tratar |
|---|---|
| Vault é antigo e pode falhar em um servidor novo | A economia fica atrás de `EconomyGateway`. O Vault 1.7.3 foi testado no 26.3. |
| Mecanismos raros escapam da proteção | Um teste para cada tipo de evento e um roteiro de ataque em servidor real. |
| `claim_logs` cresce sem limite | Gravação em lotes e prazo de retenção em `registros.guardar-dias`. |
| Apagar e recriar um mundo muda o UUID dele | Os terrenos antigos ficam sem mundo. `/terreno admin mundos associar` os liga ao mundo novo. |
