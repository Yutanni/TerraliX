package br.com.terralix;

import br.com.terralix.core.Context;
import br.com.terralix.economy.EconomyGateway;
import br.com.terralix.economy.FakeEconomy;
import br.com.terralix.economy.rental.ContainerAccess;
import br.com.terralix.economy.rental.FakeContainerAccess;
import br.com.terralix.integration.BlockHistory;
import br.com.terralix.teleport.FakeWorldAccess;
import br.com.terralix.teleport.WorldAccess;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import org.jspecify.annotations.Nullable;

/** O plugin com o que o MockBukkit não simula trocado por uma versão simples. */
public class TestPlugin extends TerraliX {

    public final FakeEconomy economy = new FakeEconomy();
    /** O que seria contado ao CoreProtect. */
    public final List<String> history = new ArrayList<>();

    public final FakeContainerAccess containers = new FakeContainerAccess();

    /** O config.yml que já está na pasta quando o servidor liga, ou nulo para uma pasta nova. */
    public static @Nullable String existingConfig;

    /** O banco que já está na pasta quando o servidor liga, ou nulo para começar do zero. */
    public static byte @Nullable [] existingDatabase;

    @Override
    public void onEnable() {
        if (existingDatabase != null) {
            try {
                Files.createDirectories(getDataPath());
                Files.write(getDataPath().resolve("terralix.db"), existingDatabase);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }
        if (existingConfig != null) {
            try {
                Files.createDirectories(getDataPath());
                Files.writeString(getDataPath().resolve("config.yml"), existingConfig);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }
        super.onEnable();
    }

    @Override
    protected ContainerAccess containerAccess() {
        return containers;
    }

    @Override
    protected WorldAccess worldAccess() {
        return new FakeWorldAccess();
    }

    @Override
    protected BlockHistory blockHistory(Context context) {
        return (author, at, before, after) -> history.add(context.names().of(author) + " " + at.getBlockX() + " "
                + before.getMaterial() + " " + after.getMaterial());
    }

    @Override
    protected EconomyGateway economy() {
        return economy;
    }
}
