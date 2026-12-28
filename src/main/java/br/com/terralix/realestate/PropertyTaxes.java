package br.com.terralix.realestate;

import static net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.unparsed;

import br.com.terralix.claims.Claim;
import br.com.terralix.config.EstateSettings;
import br.com.terralix.core.Context;
import br.com.terralix.economy.Payments;
import br.com.terralix.social.mail.MailService;
import br.com.terralix.utils.Money;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * O imposto de propriedade. Uma dívida nunca tira o terreno de ninguém: ela só impede de anunciar. Usado na
 * thread principal.
 */
public final class PropertyTaxes {

    /** @param nextAt quando vem a próxima cobrança */
    public record Account(double debt, Instant nextAt) {
    }

    private final Context context;
    private final Market market;
    private final Payments payments;
    private final MailService mail;

    PropertyTaxes(Context context, Market market, Payments payments, MailService mail) {
        this.context = context;
        this.market = market;
        this.payments = payments;
        this.mail = mail;
    }

    public boolean isEnabled() {
        return rules().isEnabled();
    }

    public double debt(UUID player) {
        Account account = market.taxes.get(player);
        return account == null ? 0 : account.debt();
    }

    /** Quanto o jogador paga em cada cobrança, pelos terrenos que tem agora. */
    public double amount(UUID player) {
        long blocks = context.claims().usedBlocks(player) - rules().exempt();
        return blocks <= 0 ? 0 : Money.cents(blocks * rules().perBlock());
    }

    /** Cobra quem tem uma cobrança vencida. Um servidor que ficou desligado cobra uma vez só. */
    void review(Instant now) {
        if (!isEnabled() || !context.economy().isAvailable()) {
            return;
        }
        context.claims().all().stream().map(Claim::owner).distinct().forEach(owner -> {
            Account account = market.taxes.get(owner);
            if (account == null) {
                save(owner, new Account(0, now.plus(rules().interval())));
            } else if (!account.nextAt().isAfter(now)) {
                charge(owner, account, now);
            }
        });
    }

    private void charge(UUID owner, Account account, Instant now) {
        double due = amount(owner);
        boolean paid = payments.take(owner, due);
        double debt = Money.cents(account.debt() + (paid ? 0 : due));
        save(owner, new Account(debt, now.plus(rules().interval())));
        if (due > 0) {
            mail.notify(owner, paid ? "imobiliaria.imposto.cobrado" : "imobiliaria.imposto.ficou-devendo",
                    unparsed("preco", payments.format(due)), unparsed("divida", payments.format(debt)));
        }
    }

    /** Paga toda a dívida. Quem chama já usou {@link Payments#canPay}. */
    public CompletableFuture<Void> pay(UUID player) {
        Account account = market.taxes.get(player);
        double debt = debt(player);
        return account == null || debt <= 0 ? CompletableFuture.completedFuture(null)
                : payments.pay(player, debt, () -> write(player, new Account(0, account.nextAt())));
    }

    private void save(UUID player, Account account) {
        // A próxima cobrança vale já, para a revisão seguinte não cobrar de novo.
        market.taxes.put(player, account);
        context.logFailure(write(player, account), "Falha ao gravar o imposto de " + player + ".");
    }

    private CompletableFuture<Void> write(UUID player, Account account) {
        return context.write(connection -> {
            EstateRepository.save(connection, player, account);
            return (Void) null;
        }).thenRun(() -> market.taxes.put(player, account));
    }

    private EstateSettings.PropertyTax rules() {
        return market.settings().propertyTax();
    }
}
