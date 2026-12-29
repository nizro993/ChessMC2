package dev.blockknight.client;

import dev.blockknight.client.chess.LocalGame;
import dev.blockknight.client.config.ThemeConfig;
import dev.blockknight.client.gui.ChessHubScreen;
import dev.blockknight.client.gui.DuelInviteToast;
import dev.blockknight.client.online.PresenceClient;
import dev.blockknight.client.online.Wire;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.minecraft.client.gui.screen.GameMenuScreen;
import net.minecraft.client.gui.screen.TitleScreen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.MinecraftClient;
import net.minecraft.text.Text;

public final class BlockKnightClient implements ClientModInitializer {
    public static final LocalGame GAME = new LocalGame();
    public static final PresenceClient PRESENCE = new PresenceClient();

    @Override public void onInitializeClient() {
        ThemeConfig.load();
        ScreenEvents.AFTER_INIT.register((client, screen, width, height) -> {
            if (screen instanceof GameMenuScreen || screen instanceof TitleScreen) {
                Screens.getButtons(screen).add(ButtonWidget.builder(Text.literal("BlockKnight"),
                        button -> client.setScreen(new ChessHubScreen(screen, GAME)))
                        .dimensions(8, 8, 102, 20).build());
            }
        });
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            PRESENCE.tick();
            Wire.State newlyAccepted = PRESENCE.takeAcceptedState();
            if (newlyAccepted != null) ChessHubScreen.onDuelAccepted(newlyAccepted);
            for (Wire.IncomingInvite invite : PRESENCE.drainNewInvites()) {
                client.getToastManager().add(new DuelInviteToast(invite.from(), invite.minutes()));
            }
            for (Wire.InviteUpdate update : PRESENCE.drainUpdates()) {
                if ("accepted".equals(update.status()) && update.state() != null) {
                    ChessHubScreen.onDuelAccepted(update.state());
                }
            }
        });
    }
}
