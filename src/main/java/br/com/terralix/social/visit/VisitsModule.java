package br.com.terralix.social.visit;

import br.com.terralix.claims.ClaimsModule;
import br.com.terralix.core.Module;
import br.com.terralix.teleport.TeleportModule;
import java.util.Set;

/** Liga as visitas, os favoritos e as avaliações. */
public final class VisitsModule implements Module {

    private final VisitBook book;
    private final VisitTracker tracker;
    private final VisitTravel travel;

    public VisitsModule(VisitBook book, VisitTracker tracker, VisitTravel travel) {
        this.book = book;
        this.tracker = tracker;
        this.travel = travel;
    }

    @Override
    public String id() {
        return VisitBook.MODULE;
    }

    @Override
    public Set<String> dependencies() {
        return Set.of(ClaimsModule.ID, TeleportModule.ID);
    }

    @Override
    public void enable() {
        book.start();
        tracker.start();
    }

    @Override
    public void disable() {
        tracker.stop();
        travel.clear();
        book.stop();
    }
}
