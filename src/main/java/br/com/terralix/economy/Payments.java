package br.com.terralix.economy;

import static net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.unparsed;

import br.com.terralix.core.Context;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;
import org.bukkit.entity.Player;

/** Cobra pelo que os jogadores fazem no plugin e devolve o dinheiro quando algo falha. Usado na thread principal. */
public final class Payments {

    /** A economia recusou a cobrança, embora o jogador parecesse ter o valor. */
    public static final class RefusedException extends RuntimeException {

        private static final long serialVersionUID = 1L;
    }

    /** Liga os preços do plugin e a loja. O aluguel é um negócio entre jogadores e não depende dele. */
    public static final String MODULE = "economia";

    private final Context context;
    private final EconomyGateway economy;

    public Payments(Context context) {
        this.context = context;
        this.economy = context.economy();
    }

    /** Um preço do config.yml, que só vale com o módulo ligado. */
    public double price(double configured) {
        return context.isActive(MODULE) ? configured : 0;
    }

    public void sendReceipt(Player player, double price) {
        if (price > 0) {
            context.messages().get().send(player, "dinheiro.pagou", unparsed("preco", format(price)));
        }
    }

    public String format(double price) {
        return economy.isAvailable() ? economy.format(price) : String.format(Locale.ROOT, "%.2f", price);
    }

    /** Se o jogador consegue pagar. Se não, ele já foi avisado do motivo. */
    public boolean canPay(Player player, double price) {
        if (price <= 0) {
            return true;
        }
        if (!economy.isAvailable()) {
            context.messages().get().send(player, "dinheiro.sem-economia");
            return false;
        }
        if (!economy.has(player.getUniqueId(), price)) {
            context.messages().get().send(player, "dinheiro.falta", unparsed("preco", format(price)),
                    unparsed("saldo", format(economy.balance(player.getUniqueId()))));
            return false;
        }
        return true;
    }

    /**
     * Cobra e só então faz {@code work}. Se ele falhar, o dinheiro volta.
     *
     * @param work termina na thread principal
     * @return falha com {@link RefusedException} se não deu para cobrar
     */
    public <T> CompletableFuture<T> pay(UUID player, double price, Supplier<CompletableFuture<T>> work) {
        if (price <= 0) {
            return work.get();
        }
        if (!economy.withdraw(player, price)) {
            return CompletableFuture.failedFuture(new RefusedException());
        }
        return work.get().whenComplete((ignored, error) -> {
            if (error != null) {
                give(player, price, "devolução de uma compra que falhou");
            }
        });
    }

    /** Entrega dinheiro. Uma recusa vai para o console, com o que a administração precisa para acertar. */
    public boolean give(UUID player, double amount, String reason) {
        boolean given = amount <= 0 || economy.deposit(player, amount);
        if (!given) {
            context.logger().severe("A economia recusou " + format(amount) + " para " + player + " (" + reason + ").");
        }
        return given;
    }

    /** Tira dinheiro sem avisar ninguém. @return falso se o jogador não tem o valor */
    public boolean take(UUID player, double amount) {
        return amount <= 0 || economy.isAvailable() && economy.has(player, amount) && economy.withdraw(player, amount);
    }
}
