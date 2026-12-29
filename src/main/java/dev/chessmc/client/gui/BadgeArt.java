package dev.chessmc.client.gui;
import dev.chessmc.client.chess.MoveCategory;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gl.RenderPipelines;
import net.minecraft.util.Identifier;
import java.util.Locale;
final class BadgeArt {
    static void draw(DrawContext c,MoveCategory cat,int x,int y,int size){
        if(cat==null||size<6)return;
        var id=Identifier.of("chessmc","textures/gui/badges/"+cat.name().toLowerCase(Locale.ROOT)+".png");
        c.drawTexture(RenderPipelines.GUI_TEXTURED,id,x,y,0,0,size,size,48,48,48,48);
    }
}
