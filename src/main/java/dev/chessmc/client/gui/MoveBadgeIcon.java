package dev.chessmc.client.gui;

import dev.chessmc.client.chess.MoveCategory;
import net.minecraft.client.gl.RenderPipelines;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.util.Identifier;

/** Small, crisp, purpose-drawn evaluation icons. */
final class MoveBadgeIcon {
    private static final java.util.EnumMap<MoveCategory,Identifier> ICONS=new java.util.EnumMap<>(MoveCategory.class);
    static {for(MoveCategory category:MoveCategory.values())ICONS.put(category,Identifier.of("chessmc","textures/gui/evals/"+category.name().toLowerCase(java.util.Locale.ROOT)+".png"));}
    private MoveBadgeIcon() {}

    static void draw(DrawContext context, MoveCategory category, int x, int y, int size) {
        if (category == null || size <= 0) return;
        context.drawTexture(RenderPipelines.GUI_TEXTURED, ICONS.get(category), x, y, 0, 0, size, size, 64, 64, 64, 64);
    }
}
