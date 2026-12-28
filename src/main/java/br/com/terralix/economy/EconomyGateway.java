package br.com.terralix.economy;

import java.util.UUID;

/**
 * O dinheiro do servidor. É a única porta para o plugin de economia, então o resto do código não
 * sabe qual é ele. Deve ser usado na thread principal.
 */
public interface EconomyGateway {

    /** Falso se nenhum plugin de economia está ligado. */
    boolean isAvailable();

    boolean has(UUID player, double amount);

    /** @return falso se o jogador não tem o valor ou se a economia recusou */
    boolean withdraw(UUID player, double amount);

    /** @return falso se a economia recusou */
    boolean deposit(UUID player, double amount);

    double balance(UUID player);

    /** O valor escrito como o servidor mostra o dinheiro dele. */
    String format(double amount);
}
