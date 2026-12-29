# Comandos, permissões, menus e placeholders

`/terreno` sozinho abre o menu principal. Tudo o que os menus fazem também tem um comando.

`<obrigatório>` precisa ser escrito, `[opcional]` pode ficar de fora, e `a|b` é uma escolha. Muitos comandos
valem para o terreno em que a pessoa está. A permissão libera o comando; o que ele pode fazer em cada
terreno depende do cargo.

## Comandos

### Terrenos

| Comando | O que faz | Permissão |
|---|---|---|
| `/terreno` | Abre o menu principal | `terralix.comando.terreno` |
| `/terreno ajuda` | Mostra esta lista | `terralix.comando.terreno` |
| `/proteger` | Entrega a Pá de Proteção | `terralix.terreno.criar` |
| `/terreno criar [nome]` | Escolhe o nome do próximo terreno | `terralix.terreno.criar` |
| `/terreno cancelar` | Cancela a seleção | `terralix.terreno.criar` |
| `/terreno deletar` | Exclui o terreno em que você está | `terralix.terreno.deletar` |
| `/terreno info` | Mostra os dados do terreno em que você está | `terralix.terreno.info` |
| `/terreno listar` | Lista os seus terrenos | `terralix.terreno.listar` |
| `/terreno saldo` | Mostra seus blocos: de onde vieram e quantos sobram | `terralix.terreno.listar` |
| `/terreno tutorial` | Mostra os primeiros passos de um terreno | `terralix.terreno.criar` |
| `/terreno nome <nome>` | Muda o nome do terreno | `terralix.terreno.editar` |
| `/terreno descricao [texto]` | Muda a descrição; sem texto, remove | `terralix.terreno.editar` |
| `/terreno expandir <blocos> [direção]` | Aumenta o terreno para onde você olha, ou na direção escolhida | `terralix.terreno.tamanho` |
| `/terreno reduzir <blocos> [direção]` | Diminui o terreno | `terralix.terreno.tamanho` |
| `/terreno evoluir` | Sobe o nível do terreno | `terralix.terreno.evoluir` |
| `/terreno transferir <jogador>` | Passa o terreno para outro jogador | `terralix.terreno.transferir` |
| `/terreno abandonar` | Deixa o terreno e libera a área | `terralix.terreno.abandonar` |
| `/terreno regras [regra] [sim\|nao\|padrao]` | Escolhe o que pode acontecer no terreno, como PvP e monstros | `terralix.terreno.regras` |
| `/terreno voar` | Liga ou desliga o voo nos seus terrenos | `terralix.terreno.voar` |
| `/terreno quem` | Mostra quem pode mexer onde você está | `terralix.terreno.membro` |

### Membros, permissões e subterrenos

| Comando | O que faz | Permissão |
|---|---|---|
| `/terreno chat [mensagem]` | Conversa só com quem faz parte do terreno; sem texto, liga ou desliga | `terralix.terreno.chat` |
| `/trust <jogador>` | Convida um jogador como construtor | `terralix.terreno.membro` |
| `/untrust <jogador>` | Tira um jogador do terreno | `terralix.terreno.membro` |
| `/terreno membro listar` | Mostra quem faz parte do terreno | `terralix.terreno.membro` |
| `/terreno membro adicionar <jogador> [cargo]` | Convida um jogador | `terralix.terreno.membro` |
| `/terreno membro remover <jogador>` | Tira um jogador do terreno | `terralix.terreno.membro` |
| `/terreno membro promover <jogador>` | Sobe o cargo de um membro | `terralix.terreno.membro` |
| `/terreno membro rebaixar <jogador>` | Desce o cargo de um membro | `terralix.terreno.membro` |
| `/terreno membro cargo <jogador> <cargo>` | Escolhe o cargo de um membro | `terralix.terreno.membro` |
| `/terreno membro cancelar <jogador>` | Cancela um convite sem resposta | `terralix.terreno.membro` |
| `/terreno membro convites` | Mostra os últimos convites do terreno | `terralix.terreno.membro` |
| `/terreno convites` | Mostra os convites que você recebeu | `terralix.terreno.convite` |
| `/terreno sair` | Deixa de fazer parte do terreno em que você está | `terralix.terreno.convite` |
| `/terreno permissao` | Mostra o que cada um pode fazer no terreno | `terralix.terreno.permissao` |
| `/terreno permissao cargo <cargo> <permissão> <permitir\|negar\|padrao>` | Muda o que um cargo pode fazer | `terralix.terreno.permissao` |
| `/terreno permissao jogador <jogador> <permissão> <permitir\|negar\|padrao>` | Muda o que um jogador pode fazer | `terralix.terreno.permissao` |
| `/terreno sub criar <nome>` | Cria um subterreno com dois cliques da ferramenta | `terralix.terreno.subterreno` |
| `/terreno sub listar` | Lista os subterrenos do terreno | `terralix.terreno.subterreno` |
| `/terreno sub info` | Mostra os dados do subterreno em que você está | `terralix.terreno.subterreno` |
| `/terreno sub nome <nome>` | Muda o nome do subterreno | `terralix.terreno.subterreno` |
| `/terreno sub altura <de> <até>` | Muda a altura do subterreno | `terralix.terreno.subterreno` |
| `/terreno sub restrito <sim\|nao>` | Limita o subterreno a quem for autorizado | `terralix.terreno.subterreno` |
| `/terreno sub autorizar <jogador>` | Libera tudo no subterreno para um jogador | `terralix.terreno.permissao` |
| `/terreno sub desautorizar <jogador>` | Tira as permissões dadas a um jogador no subterreno | `terralix.terreno.permissao` |
| `/terreno sub permissao` | Mostra e muda as permissões só do subterreno | `terralix.terreno.permissao` |
| `/terreno sub deletar` | Exclui o subterreno | `terralix.terreno.subterreno` |

### Visitação

| Comando | O que faz | Permissão |
|---|---|---|
| `/terreno visitar <terreno>` | Vai até um terreno | `terralix.social.visitar` |
| `/terreno central` | Procura terrenos para visitar | `terralix.social.visitar` |
| `/terreno favoritos` | Lista seus terrenos favoritos | `terralix.social.visitar` |
| `/terreno favorito adicionar\|remover <terreno>` | Muda a lista de favoritos | `terralix.social.visitar` |
| `/terreno avaliar <1 a 5> [comentário]` | Dá uma nota ao terreno em que você está | `terralix.social.visitar` |
| `/terreno avaliacoes` | Mostra as notas do terreno | `terralix.social.visitar` |
| `/terreno acesso <privado\|publico\|autorizacao\|convite>` | Escolhe quem pode visitar o terreno | `terralix.terreno.visitacao` |
| `/terreno categoria <categoria>` | Diz do que o terreno é | `terralix.terreno.visitacao` |
| `/terreno boasvindas [texto]` | Muda o que os visitantes leem ao entrar; sem texto, remove | `terralix.terreno.visitacao` |
| `/terreno entrada [remover]` | Faz os visitantes chegarem onde você está | `terralix.terreno.visitacao` |
| `/terreno bloquear\|desbloquear <jogador>` | Impede ou libera a entrada de alguém | `terralix.terreno.visitacao` |
| `/terreno convidado adicionar\|remover <jogador>` | Deixa alguém visitar um terreno fechado | `terralix.terreno.visitacao` |
| `/terreno visitantes` | Mostra o livro de visitantes | `terralix.terreno.visitacao` |

### Portais, anúncios, mapa e registros

| Comando | O que faz | Permissão |
|---|---|---|
| `/terreno mapa` | Mostra os limites dos terrenos próximos | `terralix.terreno.mapa` |
| `/terreno logs [filtros]` | Mostra quem mexeu no terreno | `terralix.terreno.logs` |
| `/terreno estatisticas` | Mostra os números do terreno | `terralix.terreno.info` |
| `/terreno explorar` | Desenha um mapa dos terrenos em volta | `terralix.terreno.mapa` |
| `/terreno cor <cor>` | Muda a cor dos limites do terreno | `terralix.terreno.editar` |
| `/terreno portal criar <terreno>` | Cria um portal para outro terreno onde você está | `terralix.social.portal` |
| `/terreno portal listar` | Lista os portais do terreno | `terralix.social.portal` |
| `/terreno portal remover` | Tira o portal em que você está | `terralix.social.portal` |
| `/terreno anunciar` | Divulga o terreno para todo o servidor | `terralix.social.anunciar` |

### Economia e aluguel

| Comando | O que faz | Permissão |
|---|---|---|
| `/terreno cofre` | Mostra o dinheiro que os membros guardam juntos | `terralix.terreno.cofre` |
| `/terreno cofre depositar <valor>` | Põe dinheiro no cofre do terreno | `terralix.terreno.cofre` |
| `/terreno cofre retirar <valor>` | Tira dinheiro do cofre do terreno | `terralix.terreno.cofre` |
| `/terreno loja` | Mostra o que dá para comprar | `terralix.economia.loja` |
| `/terreno comprar <item>` | Aumenta um limite do terreno, ou quantos você pode ter | `terralix.economia.loja` |
| `/terreno aluguel` | Mostra o que você aluga | `terralix.economia.aluguel` |
| `/terreno aluguel listar` | Lista os subterrenos para alugar | `terralix.economia.aluguel` |
| `/terreno aluguel alugar` | Aluga o subterreno em que você está | `terralix.economia.aluguel` |
| `/terreno aluguel aceitar\|recusar` | Responde à proposta que um dono fez a você | `terralix.economia.aluguel` |
| `/terreno aluguel contrato` | Mostra o contrato do lugar, ou as condições para alugar | `terralix.economia.aluguel` |
| `/terreno aluguel pagar` | Paga a cobrança atrasada ou adianta a próxima | `terralix.economia.aluguel` |
| `/terreno aluguel automatico <sim\|nao>` | Escolhe se o contrato continua sozinho no fim | `terralix.economia.aluguel` |
| `/terreno aluguel cancelar` | Termina um contrato antes da hora | `terralix.economia.aluguel` |
| `/terreno aluguel autorizar <jogador> [tempo]` | Divide o lugar que você aluga com alguém, para sempre ou por um tempo como 2h | `terralix.economia.aluguel` |
| `/terreno aluguel desautorizar <jogador>` | Tira o acesso de alguém ao lugar que você aluga | `terralix.economia.aluguel` |
| `/terreno aluguel entregar` | Avisa que você já retirou suas coisas, antes do prazo | `terralix.economia.aluguel` |
| `/terreno aluguel buscar` | Entrega o que está no seu guarda-volumes | `terralix.economia.aluguel` |
| `/terreno aluguel oferecer <preço> <prazo> [cobranças] [caução]` | Põe o subterreno para alugar, com cobrança diario, semanal, quinzenal, mensal ou como 12h | `terralix.economia.aluguel` |
| `/terreno aluguel propor <jogador> <preço> <prazo> [cobranças] [caução]` | Faz uma proposta de aluguel só para um jogador | `terralix.economia.aluguel` |
| `/terreno aluguel permissao <ação\|tudo> <sim\|nao>` | Escolhe o que o inquilino pode fazer | `terralix.economia.aluguel` |
| `/terreno aluguel dividir <sim\|nao>` | Escolhe se o inquilino pode autorizar outras pessoas | `terralix.economia.aluguel` |
| `/terreno aluguel regras <texto\|limpar>` | Escreve as regras mostradas antes de alugar | `terralix.economia.aluguel` |
| `/terreno aluguel retirar` | Tira o subterreno do aluguel | `terralix.economia.aluguel` |
| `/terreno aluguel pagamentos` | Mostra os últimos pagamentos | `terralix.economia.aluguel` |

### Comandos da imobiliária

| Comando | O que faz | Permissão |
|---|---|---|
| `/terreno imobiliaria` | Resume o mercado e o que você tem nele | `terralix.imobiliaria.usar` |
| `/terreno imobiliaria listar` | Lista os terrenos à venda | `terralix.imobiliaria.usar` |
| `/terreno imobiliaria buscar <filtros>` | Procura por preço, tamanho, categoria e outros filtros | `terralix.imobiliaria.usar` |
| `/terreno imobiliaria ver <número>` | Mostra um anúncio | `terralix.imobiliaria.usar` |
| `/terreno imobiliaria visitar <número> [ponto]` | Leva você para conhecer o terreno por um tempo | `terralix.imobiliaria.usar` |
| `/terreno imobiliaria voltar` | Termina a visita guiada | `terralix.imobiliaria.usar` |
| `/terreno imobiliaria comprar <número> [parcelado]` | Compra um terreno à vista ou em parcelas | `terralix.imobiliaria.usar` |
| `/terreno imobiliaria favoritar <número>` | Guarda ou tira um anúncio dos favoritos | `terralix.imobiliaria.usar` |
| `/terreno imobiliaria favoritos` | Lista os seus anúncios favoritos | `terralix.imobiliaria.usar` |
| `/terreno imobiliaria vender <preço>` | Põe o terreno em que você está à venda ou muda o preço | `terralix.imobiliaria.usar` |
| `/terreno imobiliaria titulo\|descricao <texto>` | Muda o que o anúncio diz; com limpar, remove | `terralix.imobiliaria.usar` |
| `/terreno imobiliaria categoria <categoria>` | Muda a categoria do anúncio | `terralix.imobiliaria.usar` |
| `/terreno imobiliaria negociar <sim\|nao>` | Aceita ou não propostas de outro valor | `terralix.imobiliaria.usar` |
| `/terreno imobiliaria parcelar <entrada %> <parcelas> <dias> [juros %]` | Vende também em parcelas; com nao, só à vista | `terralix.imobiliaria.usar` |
| `/terreno imobiliaria ponto [limpar]` | Marca de onde os visitantes veem o terreno | `terralix.imobiliaria.usar` |
| `/terreno imobiliaria destacar` | Paga para o anúncio aparecer antes dos outros | `terralix.imobiliaria.usar` |
| `/terreno imobiliaria retirar` | Tira o terreno da imobiliária | `terralix.imobiliaria.usar` |
| `/terreno imobiliaria anuncios` | Lista os seus anúncios | `terralix.imobiliaria.usar` |
| `/terreno imobiliaria alugar <preço> <prazo> [cobranças] [caução]` | Põe o terreno inteiro para alugar | `terralix.imobiliaria.usar` |
| `/terreno imobiliaria proposta <número> <valor>` | Oferece outro valor por um terreno | `terralix.imobiliaria.usar` |
| `/terreno imobiliaria propostas` | Mostra as propostas em aberto | `terralix.imobiliaria.usar` |
| `/terreno imobiliaria aceitar\|recusar <proposta>` | Responde a uma proposta ou desiste dela | `terralix.imobiliaria.usar` |
| `/terreno imobiliaria contraproposta <proposta> <valor>` | Responde com outro valor | `terralix.imobiliaria.usar` |
| `/terreno imobiliaria leiloes` | Lista os leilões | `terralix.imobiliaria.usar` |
| `/terreno imobiliaria leilao criar <lance> <duração> [aumento] [mínimo]` | Leiloa o terreno em que você está | `terralix.imobiliaria.usar` |
| `/terreno imobiliaria leilao cancelar` | Cancela um leilão que ainda não tem lances | `terralix.imobiliaria.usar` |
| `/terreno imobiliaria lance <número> <valor> [máximo]` | Dá um lance, que o plugin aumenta sozinho até o máximo | `terralix.imobiliaria.usar` |
| `/terreno imobiliaria lances <número>` | Mostra os últimos lances | `terralix.imobiliaria.usar` |
| `/terreno imobiliaria parcelas` | Mostra as parcelas a pagar e a receber | `terralix.imobiliaria.usar` |
| `/terreno imobiliaria pagar\|quitar <número>` | Adianta uma parcela ou paga todas | `terralix.imobiliaria.usar` |
| `/terreno imobiliaria historico` | Lista o que você comprou e vendeu | `terralix.imobiliaria.usar` |
| `/terreno imobiliaria contrato <venda> [livro]` | Abre o contrato de uma venda ou entrega uma cópia | `terralix.imobiliaria.usar` |
| `/terreno imobiliaria avaliacao [número]` | Estima quanto o terreno vale | `terralix.imobiliaria.usar` |
| `/terreno imobiliaria valorizacao [número]` | Mostra por quanto o terreno já foi vendido | `terralix.imobiliaria.usar` |
| `/terreno imobiliaria mercado` | Mostra quanto se vendeu nos últimos 30 dias | `terralix.imobiliaria.usar` |
| `/terreno imobiliaria impostos [pagar]` | Mostra ou paga o imposto dos terrenos | `terralix.imobiliaria.usar` |
| `/terreno imobiliaria servidor <sim\|nao>` | Vende um terreno seu em nome do servidor | `terralix.admin.imobiliaria` |
| `/terreno imobiliaria remover <número>` | Tira qualquer anúncio, inclusive um leilão | `terralix.admin.imobiliaria` |

### Teleporte

| Comando | O que faz | Permissão |
|---|---|---|
| `/tpa <jogador>` | Pede para ir até um jogador | `terralix.teleporte.tpa` |
| `/tpahere <jogador>` | Pede para um jogador vir até você | `terralix.teleporte.tpahere` |
| `/tpaccept [jogador]` | Aceita um pedido de teleporte | `terralix.teleporte.tpa` |
| `/tpdeny [jogador]` | Recusa um pedido de teleporte | `terralix.teleporte.tpa` |
| `/tpcancel` | Desiste de um pedido ou de um teleporte | `terralix.teleporte.tpa` |
| `/tpblock <jogador>` | Bloqueia ou desbloqueia um jogador | `terralix.teleporte.tpa` |
| `/tptoggle` | Liga ou desliga os pedidos de teleporte | `terralix.teleporte.tpa` |
| `/back` | Volta para onde você estava ou morreu | `terralix.teleporte.back` |

### Homes e warps

| Comando | O que faz | Permissão |
|---|---|---|
| `/sethome [nome]` | Cria uma home aqui | `terralix.homes.usar` |
| `/home [nome] \| /home <jogador> <nome>` | Vai até uma home sua ou de um amigo | `terralix.homes.usar` |
| `/homes` | Lista suas homes | `terralix.homes.usar` |
| `/delhome <nome>` | Exclui uma home | `terralix.homes.usar` |
| `/renamehome <antigo> <novo>` | Muda o nome de uma home | `terralix.homes.usar` |
| `/homes principal <nome>` | Escolhe a home principal | `terralix.homes.usar` |
| `/homes descricao <nome> [texto]` | Muda a descrição de uma home | `terralix.homes.usar` |
| `/homes compartilhar\|descompartilhar <nome> <jogador>` | Deixa um amigo usar uma home sua | `terralix.homes.usar` |
| `/homes amigos` | Lista as homes compartilhadas com você | `terralix.homes.usar` |
| `/homes historico` | Mostra quem usou suas homes | `terralix.homes.usar` |
| `/warp [nome]` | Lista os warps ou vai até um deles | `terralix.warps.usar` |

### Correio, reputação e preferências

| Comando | O que faz | Permissão |
|---|---|---|
| `/terreno reputacao [jogador]` | Mostra a reputação de alguém | `terralix.social.perfil` |
| `/terreno conquistas [jogador]` | Mostra as conquistas de alguém | `terralix.social.perfil` |
| `/terreno preferencias` | Liga e desliga avisos | `terralix.social.perfil` |
| `/correio` | Mostra suas mensagens | `terralix.social.correio` |
| `/correio enviar <jogador> <texto>` | Manda uma mensagem, mesmo para quem está fora | `terralix.social.correio` |
| `/correio limpar` | Apaga todas as suas mensagens | `terralix.social.correio` |

### Administração

| Comando | O que faz | Permissão |
|---|---|---|
| `/terreno admin bypass` | Liga ou desliga o acesso a todos os terrenos | `terralix.admin.bypass` |
| `/terreno admin listar [página]` | Lista todos os terrenos | `terralix.admin.terrenos` |
| `/terreno admin visualizar <jogador>` | Mostra os terrenos de um jogador | `terralix.admin.terrenos` |
| `/terreno admin ir <id>` | Leva você até um terreno | `terralix.admin.terrenos` |
| `/terreno admin permissoes <jogador>` | Mostra o que um jogador pode fazer onde você está | `terralix.admin.terrenos` |
| `/terreno admin sobreposicoes` | Procura terrenos sobrepostos | `terralix.admin.terrenos` |
| `/terreno admin estatisticas` | Mostra os números do servidor | `terralix.admin.terrenos` |
| `/terreno admin historico [página]` | Mostra o que foi feito nos terrenos | `terralix.admin.terrenos` |
| `/terreno admin deletar <id>` | Tira um terreno do dono; dá para restaurar | `terralix.admin.deletar` |
| `/terreno admin transferir <id> <jogador>` | Passa um terreno para outro jogador | `terralix.admin.editar` |
| `/terreno admin expandir <id> <quantidade>` | Aumenta um terreno para todos os lados | `terralix.admin.editar` |
| `/terreno admin forcarentrada <jogador> <id>` | Leva um jogador para dentro de um terreno | `terralix.admin.editar` |
| `/terreno admin mundos` | Lista e reassocia mundos dos terrenos | `terralix.admin.editar` |
| `/terreno admin inativos` | Lista os terrenos parados | `terralix.admin.inatividade` |
| `/terreno admin inativo liberar\|manter <id>` | Libera ou mantém um terreno parado | `terralix.admin.inatividade` |
| `/terreno admin rollback <filtros>` | Mostra o que seria desfeito, com os filtros de /terreno logs | `terralix.admin.rollback` |
| `/terreno admin rollback confirmar\|cancelar\|desfazer` | Desfaz, desiste ou refaz o último rollback | `terralix.admin.rollback` |
| `/terreno admin saldo <jogador> [blocos]` | Mostra o saldo de blocos de um jogador, ou dá e tira blocos | `terralix.admin.editar` |
| `/terreno admin entregas <jogador>` | Confere uma entrega que foi interrompida quando o servidor caiu | `terralix.admin.editar` |
| `/terreno admin entregas chegou\|confirmar itens\|dinheiro` | Encerra o que chegou, ou manda entregar de novo | `terralix.admin.editar` |
| `/terreno admin importar griefprevention` | Traz os terrenos do GriefPrevention, depois de mostrar o que vai mudar | `terralix.admin.importar` |
| `/terreno admin reputacao <jogador> <pontos> [motivo]` | Dá ou tira reputação | `terralix.admin.reputacao` |
| `/warpadmin` | Cria e muda warps | `terralix.admin.warp` |
| `/terreno admin status` | Mostra o estado do plugin | `terralix.admin.status` |
| `/terreno admin reload` | Recarrega config.yml e messages.yml | `terralix.admin.reload` |
| `/terreno admin backup` | Cria um backup do banco de dados | `terralix.admin.backup` |
| `/terreno admin abandonados` | Lista os terrenos abandonados | `terralix.admin.restaurar` |
| `/terreno admin restaurar <id>` | Devolve um terreno abandonado ao dono | `terralix.admin.restaurar` |

Outros detalhes:

- `/terrenos` é um atalho para `/terreno`, e `/terreno subterreno` é o mesmo que `/terreno sub`.
- **Convites, transferências e pedidos de visita:** a mensagem que chega tem botões. Os comandos deles são
  `/terreno convite aceitar|recusar <número>`, `/terreno transferencia aceitar|recusar` e
  `/terreno visita aceitar|recusar <jogador> <número do terreno>`.
- **Aviso de entrada:** quem entra no terreno de outra pessoa vê o nome dele e o do dono no meio da tela, com um som.
  Cada jogador pode desligar o seu com `/terreno preferencias`. O servidor muda o aviso em `visitas.aviso-de-entrada`,
  no `config.yml`.
- **Regras do terreno:** pvp, monstros, animais, explosoes, fogo, criaturas, plantas, folhas, gelo, fome, queda,
  perolas e mapa. Com `sim`, aquilo pode acontecer; com `nao`, não pode; com `padrao`, vale o que o servidor escolheu
  em `regras`, no `config.yml`. As que estão em `regras.travadas` ninguém muda.
- **Chat do terreno:** vale para o terreno em que a pessoa está ou, longe dele, para o da última conversa.
- **Cofre:** o que está nele volta para o dono quando o terreno é vendido, transferido, abandonado ou apagado.
- **Saldo de blocos:** `/terreno admin saldo Nome 1000` dá blocos, e com um número negativo tira.
- **Permissões do terreno:** construir, quebrar, baus, fornalhas, animais, portas, redstone, veiculos, colheita,
  mecanismos ou tudo. O valor é permitir, negar ou padrao.
- **Filtros de `/terreno logs`:** `jogador:nome`, `acao:tipo`, `tempo:2h`, `raio:10` e `pagina:2`. Os tipos são
  quebrar, colocar, mudar, bau, matar, invasao e gestao.
- **`/terreno admin rollback`:** pede sempre um `tempo:`. Sem `raio:`, vale para o terreno em que a pessoa está.
  Ele mostra uma prévia que só o administrador vê, e nada muda até `confirmar`. Blocos mudados depois e baús com
  itens ficam como estão.
- **`/warpadmin`:** criar, excluir, local, icone, descricao, permissao, custo e espera.
- **Mundo recriado:** `/terreno admin mundos` mostra os terrenos sem mundo, e
  `/terreno admin mundos associar` os liga a outro.

## Aluguel

O aluguel é de um subterreno. Os números abaixo são os originais e mudam na seção `aluguel` do `config.yml`.

- **Oferecer:** `/terreno aluguel oferecer <preço> <prazo> [cobranças] [caução]`. O prazo é `diario`, `semanal`,
  `quinzenal`, `mensal` ou um intervalo como `12h` ou `10d`, de 1 hora a 90 dias. Em cobranças, use um número ou
  `sempre`, que é tempo indeterminado e o que vale quando nada é escrito. A caução vai até 3 vezes o aluguel.
- **Propor:** `/terreno aluguel propor` faz o mesmo para um jogador só, que tem 48 horas para responder.
- **Condições:** permissões, regras e se o inquilino pode dividir o lugar valem para os próximos contratos. Em um
  contrato em andamento, o dono só pode dar mais permissões.
- **Baús:** precisam estar vazios na hora de alugar. Durante o contrato, o dono e os administradores do terreno só
  abrem portas e usam botões no lugar.
- **Cobrança:** automática em cada vencimento, com aviso 24 horas antes, mesmo com o inquilino fora do servidor. Ele
  pode deixar até 3 cobranças pagas.
- **Dividir:** `/terreno aluguel autorizar Nome 2h` dá acesso por um tempo. Sem o tempo, vale até o fim do contrato.
- **Sair:** o inquilino que sai antes não recebe o aluguel de volta, e o dono que encerra devolve os dias que faltam.

| Situação | O que acontece |
|---|---|
| Pagamento pendente | Faltou dinheiro no vencimento. Tudo continua funcionando, e o plugin tenta cobrar de novo a cada hora. |
| Inadimplente | Depois de 24 horas. Há uma multa de 10%, e o inquilino não constrói nem quebra até pagar. |
| Encerrado por falta de pagamento | Depois de 3 dias, ou de um intervalo entre cobranças, se ele for menor. A caução paga os dias usados e a multa, e o resto volta. |
| Retirada dos itens | Os 3 dias depois do fim. O inquilino abre baús, fornalhas e portas e leva animais e veículos. `/terreno aluguel entregar` termina antes. |
| Guarda-volumes | O que sobrou nos baús espera o antigo inquilino, sem prazo, em `/terreno aluguel buscar`. |

O tempo com o servidor desligado ou sem o plugin de economia não conta como atraso.

## Imobiliária

A imobiliária vende o terreno inteiro, com o que há nele. Os números abaixo são os originais e mudam na seção
`imobiliaria` do `config.yml`. Com `modulos.imobiliaria: false`, tudo isto some e o resto continua igual. O número de um
anúncio é o número do terreno.

- **Vender:** `/terreno imobiliaria vender <preço>` dentro do terreno. Cada jogador tem até 5 anúncios, com até 5 pontos
  de vista. Um terreno com inquilinos não pode ser vendido. Quem compra fica com o terreno e as construções; o dono e os
  membros perdem o acesso.
- **Buscar:** `/terreno imobiliaria buscar preco:..5000 tamanho:100.. categoria:rural`. Também há `texto`, `dono`, `mundo`,
  `perto` (distância em blocos), `tipo` (venda ou leilao), `parcelado:sim`, `ordem` e `pagina`.
- **Visitar:** a visita guiada dura 2 minutos. A pessoa anda e abre portas, mas não mexe em mais nada, e volta para onde
  estava no fim, ao sair do terreno ou com `/terreno imobiliaria voltar`.
- **Propostas:** valem por 48 horas. O dono aceita, recusa ou responde com outro valor, e o comprador também. O dinheiro
  só sai quando os dois concordam.
- **Leilões:** duram de 1 hora a 7 dias. Cada pessoa pode dizer o seu máximo, e o plugin cobre os outros só até onde
  precisa. O máximo fica guardado e volta se alguém passar dele. Um lance no último minuto estica o leilão. Com um preço
  mínimo, o terreno só é vendido se o lance chegar nele.
- **Parcelas:** o comprador recebe o terreno na entrada e as parcelas são cobradas sozinhas. Enquanto deve, ele não vende,
  não aluga e não muda o tamanho. Com 72 horas de atraso, o terreno volta para quem vendeu, que fica com o que já recebeu,
  e os itens dos baús vão para o guarda-volumes do comprador. O tempo com o servidor desligado não conta.
- **Contratos:** `/terreno imobiliaria contrato <venda>` abre o contrato, e com `livro` entrega uma cópia assinada.
- **Estimativa:** usa o tamanho, a distância até o spawn, o nível e as vendas por perto. É só uma sugestão.
- **Impostos:** o da venda e o dos terrenos vêm desligados. Uma dívida só impede de anunciar.
- **Terrenos do servidor:** um administrador cria o terreno, anuncia e usa `/terreno imobiliaria servidor sim`. O preço sai
  de circulação, e o anúncio mostra "Servidor" no lugar do nome.
- **Alugar o terreno inteiro:** `/terreno imobiliaria alugar 500 semanal` cria um subterreno que cobre tudo e o põe para
  alugar, com as regras da seção anterior.

## Placas

Escreva na primeira linha da frente de uma placa:

| Primeira linha | O que vira |
|---|---|
| `[terreno]` | Mostra nome, dono e visitantes do terreno em que está. Um clique mostra as informações. |
| `[visitar]` | Leva ao terreno escrito na segunda linha. |
| `[aluguel]` | Mostra preço e prazo do subterreno em que está. Um clique aluga. |

## Permissões

Para dar mais homes a um grupo, use `terralix.homes.limite.<número>`, como `terralix.homes.limite.10`. Vale o maior
entre esse número e o do `config.yml`.

| Permissão | O que libera | Padrão |
|---|---|---|
| `terralix.comando.terreno` | Permite usar /terreno. | todos |
| `terralix.terreno.criar` | Permite selecionar áreas e criar terrenos. | todos |
| `terralix.terreno.deletar` | Permite excluir os próprios terrenos. | todos |
| `terralix.terreno.editar` | Permite mudar nome e descrição dos próprios terrenos. | todos |
| `terralix.terreno.info` | Permite usar /terreno info. | todos |
| `terralix.terreno.listar` | Permite usar /terreno listar. | todos |
| `terralix.terreno.mapa` | Permite usar /terreno mapa. | todos |
| `terralix.terreno.tamanho` | Permite usar /terreno expandir e /terreno reduzir. | todos |
| `terralix.terreno.evoluir` | Permite subir o nível dos próprios terrenos. | todos |
| `terralix.terreno.transferir` | Permite passar os próprios terrenos para outro jogador. | todos |
| `terralix.terreno.abandonar` | Permite abandonar os próprios terrenos. | todos |
| `terralix.terreno.membro` | Permite usar /terreno membro, /trust e /untrust. | todos |
| `terralix.terreno.convite` | Permite ver e responder convites e sair de terrenos. | todos |
| `terralix.terreno.permissao` | Permite mudar as permissões de cargos e jogadores nos terrenos que administra. | todos |
| `terralix.terreno.subterreno` | Permite usar /terreno sub. | todos |
| `terralix.terreno.regras` | Permite usar /terreno regras nos terrenos que administra. | todos |
| `terralix.terreno.voar` | Permite voar nos terrenos de que faz parte, se o nível deles liberar. | todos |
| `terralix.terreno.voar.livre` | Voa nos terrenos de que faz parte, seja qual for o nível. | op |
| `terralix.terreno.chat` | Permite conversar só com quem faz parte do terreno. | todos |
| `terralix.terreno.cofre` | Permite usar /terreno cofre nos terrenos de que faz parte. | todos |
| `terralix.terreno.logs` | Permite usar /terreno logs nos terrenos que modera. | todos |
| `terralix.terreno.visitacao` | Permite escolher quem visita os terrenos que administra. | todos |
| `terralix.economia.loja` | Permite usar /terreno loja e /terreno comprar. | todos |
| `terralix.economia.aluguel` | Permite usar /terreno aluguel. | todos |
| `terralix.imobiliaria.usar` | Permite usar /terreno imobiliaria. | todos |
| `terralix.social.visitar` | Permite visitar, favoritar e avaliar terrenos. | todos |
| `terralix.social.perfil` | Permite ver reputação, conquistas e preferências. | todos |
| `terralix.social.correio` | Permite usar /correio. | todos |
| `terralix.social.portal` | Permite criar portais nos terrenos que administra. | todos |
| `terralix.social.placa` | Permite criar placas do plugin. | todos |
| `terralix.social.anunciar` | Permite anunciar os próprios terrenos. | todos |
| `terralix.teleporte.tpa` | Permite usar /tpa, /tpaccept, /tpdeny, /tpcancel, /tpblock e /tptoggle. | todos |
| `terralix.teleporte.tpahere` | Permite usar /tpahere. | todos |
| `terralix.teleporte.back` | Permite usar /back. | todos |
| `terralix.teleporte.imediato` | Teleportes sem espera e sem intervalo. | op |
| `terralix.homes.usar` | Permite criar e usar homes. | todos |
| `terralix.warps.usar` | Permite usar /warp. | todos |
| `terralix.admin.*` | Todas as permissões administrativas. | op |
| `terralix.admin.status` | Permite usar /terreno admin status. | op |
| `terralix.admin.reload` | Permite usar /terreno admin reload. | op |
| `terralix.admin.backup` | Permite usar /terreno admin backup. | op |
| `terralix.admin.bypass` | Permite ligar o acesso a todos os terrenos. O uso é registrado. | op |
| `terralix.admin.restaurar` | Permite ver e restaurar terrenos abandonados. | op |
| `terralix.admin.warp` | Permite criar, mudar e excluir warps. | op |
| `terralix.admin.terrenos` | Permite ver todos os terrenos e o histórico administrativo. | op |
| `terralix.admin.editar` | Permite transferir, expandir e forçar a entrada em qualquer terreno. | op |
| `terralix.admin.deletar` | Permite tirar um terreno do dono. | op |
| `terralix.admin.inatividade` | Permite liberar ou manter terrenos parados. | op |
| `terralix.admin.rollback` | Permite desfazer alterações de blocos. | op |
| `terralix.admin.reputacao` | Permite dar e tirar reputação. | op |
| `terralix.admin.importar` | Permite trazer os terrenos do GriefPrevention. | op |
| `terralix.admin.imobiliaria` | Permite tirar anúncios, cancelar leilões e vender em nome do servidor. | op |

## Placeholders

Com o PlaceholderAPI instalado, sem baixar nenhuma expansão:

| Placeholder | Mostra |
|---|---|
| `%terralix_terrenos%` | Quantos terrenos o jogador tem |
| `%terralix_terrenos_maximo%` | Quantos ele pode ter |
| `%terralix_blocos%` | A soma da área dos terrenos dele |
| `%terralix_homes%` | Quantas homes ele tem |
| `%terralix_reputacao%` | Os pontos de reputação |
| `%terralix_titulo%` | O título da reputação |
| `%terralix_terreno_atual%` | O nome do terreno em que ele está |
| `%terralix_terreno_dono%` | O dono desse terreno |
| `%terralix_terreno_nivel%` | O nível desse terreno |
| `%terralix_terreno_cargo%` | O cargo do jogador nesse terreno |

## Personalizar os menus

O `menus.yml` tem um bloco para cada menu, com `titulo`, `linhas`, `lista` e `itens`. Em cada item dá para mudar:

| Opção | O que muda |
|---|---|
| `posicao` | O lugar, contado a partir de 1. `0` esconde o item. |
| `icone` | Qualquer item do jogo, como `DIAMOND`. |
| `nome` e `descricao` | Os textos, em [MiniMessage](https://docs.papermc.io/adventure/minimessage/format/). |
| `brilho` | `true` deixa o item brilhando. |

Depois de salvar, use `/terreno admin reload`. Se houver um erro, o plugin diz qual é e continua com o arquivo anterior.
