package dev.blockknight.client.chess;

/** Target depth and bounded wall-clock budget per UCI search (not guaranteed depth). */
public record AnalysisOptions(Strength strength,int multiPv){
    public enum Strength {
        FAST("Fast",13,750), STANDARD("Standard",19,2300), DEEP("Deep",23,5500), MAXIMUM("Maximum",27,12000);
        public final String label;public final int depth,millis;
        Strength(String label,int depth,int millis){this.label=label;this.depth=depth;this.millis=millis;}
        public Strength next(){return values()[(ordinal()+1)%values().length];}
    }
    public AnalysisOptions{
        if(strength==null||(multiPv!=1&&multiPv!=3&&multiPv!=5))throw new IllegalArgumentException("Invalid analysis options");
    }
    public static AnalysisOptions defaults(){return new AnalysisOptions(Strength.STANDARD,3);}
    public AnalysisOptions nextStrength(){return new AnalysisOptions(strength.next(),multiPv);}
    public AnalysisOptions nextMultiPv(){return new AnalysisOptions(strength,multiPv==5?1:multiPv+2);}
}
