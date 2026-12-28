package br.com.terralix.commands;

/** Permissões do plugin. Cada uma também é declarada no plugin.yml. */
public final class Permissions {

    public static final String TERRENO = "terralix.comando.terreno";

    public static final String CLAIM_CREATE = "terralix.terreno.criar";
    public static final String CLAIM_DELETE = "terralix.terreno.deletar";
    public static final String CLAIM_EDIT = "terralix.terreno.editar";
    public static final String CLAIM_INFO = "terralix.terreno.info";
    public static final String CLAIM_LIST = "terralix.terreno.listar";
    public static final String CLAIM_MAP = "terralix.terreno.mapa";

    public static final String CLAIM_RESIZE = "terralix.terreno.tamanho";
    public static final String CLAIM_LEVEL_UP = "terralix.terreno.evoluir";
    public static final String CLAIM_TRANSFER = "terralix.terreno.transferir";
    public static final String CLAIM_ABANDON = "terralix.terreno.abandonar";
    public static final String CLAIM_MEMBER = "terralix.terreno.membro";
    public static final String CLAIM_INVITE = "terralix.terreno.convite";
    public static final String CLAIM_PERMISSION = "terralix.terreno.permissao";
    public static final String CLAIM_SUBDIVISION = "terralix.terreno.subterreno";

    /** Mudar o que pode acontecer no terreno, como PvP e monstros. */
    public static final String CLAIM_CHAT = "terralix.terreno.chat";
    public static final String VAULT = "terralix.terreno.cofre";
    public static final String CLAIM_FLAGS = "terralix.terreno.regras";
    public static final String FLIGHT = "terralix.terreno.voar";
    /** Voa no próprio terreno seja qual for o nível dele. */
    public static final String FLIGHT_ANY_LEVEL = "terralix.terreno.voar.livre";

    public static final String CLAIM_LOGS = "terralix.terreno.logs";
    /** Acesso, categoria, boas-vindas, ponto de entrada, bloqueados e convidados. */
    public static final String CLAIM_VISITING = "terralix.terreno.visitacao";

    public static final String SHOP = "terralix.economia.loja";
    public static final String RENTAL = "terralix.economia.aluguel";
    /** Comprar, vender, propor, dar lances e visitar pela imobiliária. */
    public static final String ESTATE = "terralix.imobiliaria.usar";
    public static final String VISIT = "terralix.social.visitar";
    public static final String PROFILE = "terralix.social.perfil";
    public static final String MAIL = "terralix.social.correio";
    public static final String PORTAL = "terralix.social.portal";
    public static final String SIGN = "terralix.social.placa";
    public static final String ADVERTISE = "terralix.social.anunciar";

    public static final String TPA = "terralix.teleporte.tpa";
    public static final String TPA_HERE = "terralix.teleporte.tpahere";
    public static final String BACK = "terralix.teleporte.back";
    /** Teleportes sem espera e sem intervalo. O combate continua impedindo. */
    public static final String TELEPORT_INSTANT = "terralix.teleporte.imediato";
    public static final String HOME = "terralix.homes.usar";
    public static final String WARP = "terralix.warps.usar";

    public static final String ADMIN_STATUS = "terralix.admin.status";
    public static final String ADMIN_RELOAD = "terralix.admin.reload";
    public static final String ADMIN_BACKUP = "terralix.admin.backup";
    public static final String ADMIN_BYPASS = "terralix.admin.bypass";
    public static final String ADMIN_RESTORE = "terralix.admin.restaurar";

    /** Ver qualquer terreno, as permissões dele e o histórico administrativo. */
    public static final String ADMIN_CLAIMS = "terralix.admin.terrenos";
    /** Transferir, expandir e colocar jogadores em qualquer terreno. */
    public static final String ADMIN_EDIT = "terralix.admin.editar";
    public static final String ADMIN_DELETE = "terralix.admin.deletar";
    public static final String ADMIN_INACTIVE = "terralix.admin.inatividade";
    public static final String ADMIN_ROLLBACK = "terralix.admin.rollback";
    public static final String ADMIN_REPUTATION = "terralix.admin.reputacao";
    /** Tirar anúncios, cancelar leilões e vender em nome do servidor. */
    public static final String ADMIN_IMPORT = "terralix.admin.importar";
    public static final String ADMIN_ESTATE = "terralix.admin.imobiliaria";
    public static final String ADMIN_WARP = "terralix.admin.warp";

    private Permissions() {
    }
}
