package dev.chessmc.client.gui;

import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.toast.Toast;
import net.minecraft.client.toast.ToastManager;
import net.minecraft.text.Text;

/** Minecraft-style advancement toast shown when another ChessMC player challenges you. */
public final class DuelInviteToast implements Toast {
    private final String player;
    private final int minutes;
    private long shownAt = -1L;
    private Visibility visibility = Visibility.SHOW;

    public DuelInviteToast(String player, int minutes) {
        this.player = player == null ? "Игрок" : player;
        this.minutes = minutes;
    }

    @Override public int getWidth() { return 260; }
    @Override public int getHeight() { return 62; }
    @Override public Visibility getVisibility() { return visibility; }

    @Override public void update(ToastManager manager, long time) {
        if (shownAt < 0) shownAt = time;
        visibility = time - shownAt < 8500L ? Visibility.SHOW : Visibility.HIDE;
    }

    @Override public void draw(DrawContext context, TextRenderer textRenderer, long startTime) {
        int w = getWidth(), h = getHeight();
        context.fill(0, 0, w, h, 0xF0222A31);
        context.fill(0, 0, w, 2, 0xFF86C85A);
        context.fill(0, 0, 4, h, 0xFF86C85A);
        BlockAvatar.draw(context, player, 10, 15, 30);
        context.drawTextWithShadow(textRenderer, Text.literal("НОВОЕ ПРИГЛАШЕНИЕ"), 46, 8, 0xFFFFD77A);
        context.drawTextWithShadow(textRenderer, Text.literal(textRenderer.trimToWidth(player + " вызывает вас на дуэль", w-52)), 46, 25, 0xFFF4F5F6);
        context.drawTextWithShadow(textRenderer, Text.literal(textRenderer.trimToWidth(minutes + " мин • ChessMC → Дуэль", w-52)), 46, 43, 0xFFB9C4CE);
    }
}
