package br.com.terralix.teleport.home;

import br.com.terralix.utils.Place;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/** Uma residência de um jogador. {@code sharedWith} são os amigos que podem ir até ela. */
public record Home(long id, UUID owner, String name, String description, Place place, boolean primary,
                   Set<UUID> sharedWith) {

    public Home {
        sharedWith = Set.copyOf(sharedWith);
    }

    Home withName(String newName) {
        return new Home(id, owner, newName, description, place, primary, sharedWith);
    }

    Home withDescription(String newDescription) {
        return new Home(id, owner, name, newDescription, place, primary, sharedWith);
    }

    Home withPlace(Place newPlace) {
        return new Home(id, owner, name, description, newPlace, primary, sharedWith);
    }

    Home withPrimary(boolean newPrimary) {
        return new Home(id, owner, name, description, place, newPrimary, sharedWith);
    }

    Home withShared(UUID player, boolean shared) {
        Set<UUID> changed = new HashSet<>(sharedWith);
        if (shared) {
            changed.add(player);
        } else {
            changed.remove(player);
        }
        return new Home(id, owner, name, description, place, primary, changed);
    }
}
