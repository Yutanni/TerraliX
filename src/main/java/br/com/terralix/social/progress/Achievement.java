package br.com.terralix.social.progress;

import br.com.terralix.social.activity.Activity;

/** Conquistas. Os ids vão para o banco e para o messages.yml. */
public enum Achievement {

    FIRST_CLAIM("primeiro-terreno", Activity.CLAIM_CREATED, 1),
    FIRST_VISITOR("primeira-visita", Activity.VISITOR_RECEIVED, 1),
    POPULAR("terreno-famoso", Activity.VISITOR_RECEIVED, 25),
    INVITER("boa-vizinhanca", Activity.PLAYER_INVITED, 5),
    TEN_HOMES("dez-homes", Activity.HOME_CREATED, 10),
    EXPLORER("explorador", Activity.NEW_CLAIM_VISITED, 10),
    FIRST_SUBDIVISION("primeiro-subterreno", Activity.SUBDIVISION_CREATED, 1),
    BUILDER_OF_CITIES("em-ascensao", Activity.CLAIM_LEVELED_UP, 3),
    CRITIC("critico", Activity.CLAIM_RATED, 5),
    TENANT("inquilino", Activity.RENT_PAID, 1),
    LANDLORD("bom-senhorio", Activity.RENTAL_COMPLETED, 5);

    private final String id;
    private final Activity activity;
    private final int goal;

    Achievement(String id, Activity activity, int goal) {
        this.id = id;
        this.activity = activity;
        this.goal = goal;
    }

    public String id() {
        return id;
    }

    /** O que faz a conquista avançar. */
    public Activity activity() {
        return activity;
    }

    /** Quantas vezes a atividade precisa acontecer. */
    public int goal() {
        return goal;
    }
}
