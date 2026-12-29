package dev.blockknight.client;

import dev.blockknight.client.chess.LocalGame;
import dev.blockknight.client.config.ThemeConfig;
import dev.blockknight.client.gui.ChessHubScreen;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.minecraft.client.gui.screen.GameMenuScreen;
import net.minecraft.client.gui.screen.TitleScreen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.text.Text;

public final class BlockKnightClient implements ClientModInitializer {
    public static final LocalGame GAME = new LocalGame();
    @Override public void onInitializeClient() {
        ThemeConfig.load();
        ScreenEvents.AFTER_INIT.register((client, screen, width, height) -> {
            if (screen instanceof GameMenuScreen || screen instanceof TitleScreen) {
                Screens.getButtons(screen).add(ButtonWidget.builder(Text.literal("BlockKnight"),
                        button -> client.setScreen(new ChessHubScreen(screen, GAME)))
                        .dimensions(8, 8, 102, 20).build());
            }
        });
    }
}
