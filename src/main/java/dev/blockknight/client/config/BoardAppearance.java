package dev.blockknight.client.config;
import java.util.Locale;

/** Pure validated value object; ARGB color values are always opaque. */
public record BoardAppearance(BoardTheme style, BoardPalette palette, int customLight,int customDark,
                              int highlight,int arrow,boolean coordinates,boolean legalDots,int scale) {
    public BoardAppearance {
        if(style==null||palette==null)throw new IllegalArgumentException("Missing board theme");
        if(scale!=80&&scale!=90&&scale!=100)throw new IllegalArgumentException("Invalid scale");
        customLight|=0xFF000000;customDark|=0xFF000000;highlight|=0xFF000000;arrow|=0xFF000000;
    }
    public static BoardAppearance defaults(){return new BoardAppearance(BoardTheme.CLASSIC,BoardPalette.SLATE,0xD5DDE5,0x40566D,0xA5D572,0xF0A34A,true,true,100);}
    public int light(){return palette==BoardPalette.CUSTOM?customLight:palette.light;}
    public int dark(){return palette==BoardPalette.CUSTOM?customDark:palette.dark;}
    public BoardAppearance nextStyle(){return new BoardAppearance(style.next(),palette,customLight,customDark,highlight,arrow,coordinates,legalDots,scale);}
    public BoardAppearance nextPalette(){return new BoardAppearance(style,palette.next(),customLight,customDark,highlight,arrow,coordinates,legalDots,scale);}
    public BoardAppearance nextScale(){return new BoardAppearance(style,palette,customLight,customDark,highlight,arrow,coordinates,legalDots,scale==100?80:scale+10);}
    public BoardAppearance toggleCoordinates(){return new BoardAppearance(style,palette,customLight,customDark,highlight,arrow,!coordinates,legalDots,scale);}
    public BoardAppearance toggleDots(){return new BoardAppearance(style,palette,customLight,customDark,highlight,arrow,coordinates,!legalDots,scale);}
    public BoardAppearance custom(int light,int dark,int highlight,int arrow){return new BoardAppearance(style,BoardPalette.CUSTOM,light,dark,highlight,arrow,coordinates,legalDots,scale);}
    public static int parse(String color){
        if(color==null||!color.strip().matches("#?[0-9A-Fa-f]{6}"))throw new IllegalArgumentException("Цвет: #RRGGBB");
        return 0xFF000000|Integer.parseInt(color.strip().replace("#",""),16);
    }
    public static String hex(int color){return String.format(Locale.ROOT,"#%06X",color&0xFFFFFF);}
    public static int alpha(int color,int alpha){return (alpha&255)<<24|(color&0xFFFFFF);}
}
