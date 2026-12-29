package dev.chessmc.client.gui;

import net.minecraft.client.gl.RenderPipelines;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.util.Identifier;
import java.util.Locale;

/** Stable pseudo-random, original pixel blocks. Does not read or request any skins. */
final class BlockAvatar {
    private static final String[] BLOCKS={"grass","stone","copper","lapis","amber","wood","moss","amethyst"};
    static int index(String name) {
        return Math.floorMod((name==null?"":name.toLowerCase(Locale.ROOT)).hashCode(), BLOCKS.length);
    }
    static void draw(DrawContext c,String name,int x,int y,int size) {
        if(size<1)return;
        Identifier id=Identifier.of("chessmc","textures/gui/avatars/"+BLOCKS[index(name)]+".png");
        c.drawTexture(RenderPipelines.GUI_TEXTURED,id,x,y,0,0,size,size,32,32,32,32);
    }
}
