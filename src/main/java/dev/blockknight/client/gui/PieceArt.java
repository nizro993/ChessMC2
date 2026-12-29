package dev.blockknight.client.gui;

import com.github.bhlangonijr.chesslib.Piece;
import dev.blockknight.client.config.BoardTheme;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gl.RenderPipelines;
import net.minecraft.util.Identifier;
import java.util.Locale;

/** Original, fully filled Staunton-inspired sprites, not assets from any chess service. */
final class PieceArt {
    static void draw(DrawContext c, Piece p,int x,int y,int cell,BoardTheme style,int scale){
        if(p==Piece.NONE||cell<8)return;
        boolean pixel=style==BoardTheme.PIXEL;
        int tex=pixel?32:96,size=Math.max(8,cell*scale/100);
        Identifier id=Identifier.of("blockknight","textures/gui/pieces/"+(pixel?"pixel_":"")+p.name().toLowerCase(Locale.ROOT)+".png");
        c.drawTexture(RenderPipelines.GUI_TEXTURED,id,x+(cell-size)/2,y+(cell-size)/2,0,0,size,size,tex,tex,tex,tex);
    }
}
