package br.com.terralix.social.activity;

/** O que os jogadores fazem e conta para conquistas e reputação. */
public enum Activity {

    CLAIM_CREATED,
    CLAIM_LEVELED_UP,
    SUBDIVISION_CREATED,
    PLAYER_INVITED,
    MEMBER_JOINED,
    HOME_CREATED,
    /** O dono recebeu uma visita. */
    VISITOR_RECEIVED,
    /** O jogador visitou um terreno em que nunca tinha estado. */
    NEW_CLAIM_VISITED,
    CLAIM_RATED,
    /** O inquilino pagou o aluguel ao dono. */
    RENT_PAID,
    /** O dono cumpriu um contrato até o fim. */
    RENTAL_COMPLETED,
    /** O dono passou um terreno para outra pessoa. */
    CLAIM_TRANSFERRED,
    ACHIEVEMENT_UNLOCKED
}
