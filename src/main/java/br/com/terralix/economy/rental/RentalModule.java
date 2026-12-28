package br.com.terralix.economy.rental;

import br.com.terralix.claims.ClaimsModule;
import br.com.terralix.core.Context;
import br.com.terralix.core.Module;
import br.com.terralix.economy.Payments;
import br.com.terralix.social.mail.MailService;
import br.com.terralix.utils.Tasks;
import java.util.Set;
import org.bukkit.scheduler.BukkitTask;
import org.jspecify.annotations.Nullable;

/** Carrega os contratos e os revisa a cada minuto. */
public final class RentalModule implements Module {

    private final RentalService rentals;
    private final RentalReview reviews;
    private final Tasks tasks;

    private @Nullable BukkitTask review;

    public RentalModule(Context context, Payments payments, MailService mail, RentalService rentals) {
        this.rentals = rentals;
        this.reviews = new RentalReview(context, payments, mail, rentals);
        this.tasks = context.tasks();
    }

    @Override
    public String id() {
        return RentalService.MODULE;
    }

    @Override
    public Set<String> dependencies() {
        return Set.of(ClaimsModule.ID);
    }

    @Override
    public void enable() {
        rentals.activate();
        review = tasks.repeat(RentalReview.INTERVAL, reviews::run);
    }

    @Override
    public void disable() {
        if (review != null) {
            review.cancel();
            review = null;
        }
        reviews.clear();
        rentals.deactivate();
    }
}
