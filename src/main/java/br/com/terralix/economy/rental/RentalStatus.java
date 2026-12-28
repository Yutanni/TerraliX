package br.com.terralix.economy.rental;

/** A situação de um contrato. Os nomes vão para o banco. */
public enum RentalStatus {
    /** Uma proposta que ainda espera a resposta do inquilino. */
    PENDING("pendente"),
    ACTIVE("ativo"),
    /** Venceu e o inquilino não tinha o dinheiro. Ele ainda usa tudo. */
    PAYMENT_DUE("pagamento-pendente"),
    /** Atraso longo: pode haver multa, e a construção pode ficar suspensa. */
    DEFAULTED("inadimplente"),
    /** Acabou, e o inquilino está retirando os itens dele. */
    CLOSING("encerramento"),
    COMPLETED("concluido"),
    CANCELLED("cancelado");

    private final String id;

    RentalStatus(String id) {
        this.id = id;
    }

    /** Nome usado no arquivo de mensagens. */
    public String id() {
        return id;
    }

    public boolean isLate() {
        return this == PAYMENT_DUE || this == DEFAULTED;
    }
}
