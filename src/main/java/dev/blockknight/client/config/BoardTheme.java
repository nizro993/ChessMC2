package dev.blockknight.client.config;

/** Piece style, separate from the board color preset. */
public enum BoardTheme {
    CLASSIC("Classic"), PIXEL("Pixel+");
    private final String displayName;
    BoardTheme(String displayName){this.displayName=displayName;}
    public String displayName(){return displayName;}
    public BoardTheme next(){return this==CLASSIC?PIXEL:CLASSIC;}
}
