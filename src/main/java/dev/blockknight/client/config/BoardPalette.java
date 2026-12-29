package dev.blockknight.client.config;

/** Board palettes designed for BlockKnight, independent of piece resolution. */
public enum BoardPalette {
    SLATE("Сланец",0xD5DDE5,0x40566D),
    WALNUT("Орех",0xF0DCC0,0x996D4E),
    MEADOW("Луг",0xE2E6CB,0x657C69),
    OCEAN("Океан",0xD8EEF2,0x477B9B),
    DUSK("Сумерки",0xD8D2E5,0x766489),
    SAND("Песок",0xF4E6BD,0xAA805C),
    EMBER("Лава",0xE6C2AB,0x754741),
    MONO("Графит",0xDFDFDF,0x6A7078),
    ICE("Лёд",0xEDF6FF,0x9AA9BC),
    CUSTOM("Свои цвета",0xD5DDE5,0x40566D);

    public final String label;
    public final int light,dark;
    BoardPalette(String label,int light,int dark){this.label=label;this.light=0xFF000000|light;this.dark=0xFF000000|dark;}
    public BoardPalette next(){BoardPalette[] p=values();return p[(ordinal()+1)%p.length];}
}
