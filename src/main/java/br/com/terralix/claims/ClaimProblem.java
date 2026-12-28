package br.com.terralix.claims;

/** Motivo pelo qual um terreno não pode ser criado, redimensionado ou recebido. */
public enum ClaimProblem {
    WORLD_NOT_ALLOWED,
    TOO_NARROW,
    TOO_LARGE,
    TOO_MANY_CLAIMS,
    /** A soma dos terrenos do jogador passaria do saldo de blocos. */
    OVER_BALANCE,
    OVERLAPS,
    CUTS_SUBDIVISION,
    NAME_TAKEN,
    /** Está em leilão ou ainda sendo pago, e não pode mudar até lá. */
    PLEDGED
}
