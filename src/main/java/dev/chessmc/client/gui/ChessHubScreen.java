package dev.chessmc.client.gui;

import com.github.bhlangonijr.chesslib.*;
import com.github.bhlangonijr.chesslib.move.Move;
import dev.chessmc.client.api.ChessComPublicApi;
import dev.chessmc.client.api.PublicPlayerProfile;
import dev.chessmc.client.ChessMCClient;
import dev.chessmc.client.chess.*;
import dev.chessmc.client.config.*;
import dev.chessmc.client.online.*;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.text.Text;

import java.util.*;
import java.util.concurrent.*;

public final class ChessHubScreen extends Screen {
    private enum Tab { HOME, PLAY, SETUP, ONLINE, PROFILE, REVIEW, ENGINE, APPEARANCE, PRACTICE }
    private static final int BG=0xFF202225, PANEL=0xFF2B2E31, WHITE=0xFFF0F0EF, MUTED=0xFFB6B9B9, ACCENT=0xFFB5CD9D;
    private static final ExecutorService WORK = Executors.newFixedThreadPool(3, runnable -> {
        Thread t = new Thread(runnable,"ChessMC worker"); t.setDaemon(true); return t;
    });

    private static final ExecutorService ANALYSIS_WORK=Executors.newSingleThreadExecutor(r->{
        Thread t=new Thread(r,"ChessMC analysis");t.setDaemon(true);t.setPriority(Thread.MIN_PRIORITY);return t;
    });
    private final Screen parent;
    private final LocalGame game;
    private Tab tab=Tab.HOME;
    private int bx,by,cell,panelX,panelW;
    private static final OnlineClient ONLINE=new OnlineClient();
    private static final String[] BOTS={"ChessMC", "ItzRealMe", "Swight", "coldified", "Flowtives", "sweatgod", "Marlowww"};
    private int botIndex=0;
    private static final ChessEngine.Level[] BOT_LEVELS=ChessEngine.Level.values();
    private String legalCacheKey="";
    private Set<Square> legalCache=Set.of();
    private Square selected, premoveFrom, premoveTo, rightStart, dragFrom;
    private Square arrowEnd;
    private int dragMouseX,dragMouseY;
    private boolean draggingPiece=false;
    private record Arrow(Square from,Square to){}
    private final Set<Arrow> arrows=new LinkedHashSet<>();
    private boolean live=false;
    private int liveIndex=-1,liveCompletedIndex=-1;
    private Future<ChessEngine.Review> liveTask;
    private ChessEngine.Review liveResult;
    private TextFieldWidget relayField,inviteField,engineField;
    private String relayDraft=ThemeConfig.relayAddress(),inviteDraft="";
    private boolean openedOnline=false,newOnlineAfterLeave=false;
    private String presenceUiSignature="";
    private int onlineMinutes=5;
    private int rosterIndex=0,inviteIndex=0;
    private boolean incomingView=false;
    private int onlinePly=-1;
    private String onlinePhase="",onlineToken="",onlineOptions="";
    private int viewPly=-1; // -1 follows the current game; any other value is read-only.
    private final Board historyBoard=new Board();
    private String historyFen="";
    private PositionLine variation;
    private Tab variationReturn=Tab.PLAY;
    private boolean practiceFlip=false,practiceVsBot=false,showBestBefore=false,reviewInitial=false;
    private Side practiceHuman=Side.WHITE;
    private final Map<Integer,ChessEngine.Review> practiceReviews=new HashMap<>();
    private Future<PracticeResult> practiceAnalysis;
    private Future<Move> practiceBot;
    private String practiceKey="",practiceBotFen="";
    private ChessEngine.PositionEvaluation practiceEvaluation;
    private record PracticeResult(int cursor,ChessEngine.Review review,ChessEngine.PositionEvaluation position){}
    private boolean randomSide=false;
    private long automaticRevision=-1;
    private List<LocalGame.Ply> captureHistory=List.of();
    private final Map<Side,List<Piece>> captureCache=new EnumMap<>(Side.class);
    private List<BrilliantMoveArchive.Entry> brilliantEntries=List.of();
    private List<LocalGame.Ply> notationSource=List.of();
    private String[] notation=new String[0];
    private List<Move> promotion=List.of();
    private boolean flipped;
    private LocalGame.Mode nextMode;
    private ChessEngine.Level nextLevel;
    private Side nextSide;
    private int nextMinutes;
    private Future<Move> bot;
    private String botFen;
    private TextFieldWidget username;
    private String usernameDraft=ThemeConfig.publicUsername();
    private Future<ProfileResult> profileTask;
    private PublicPlayerProfile profile;
    private List<ChessComPublicApi.PublicGame> archive=List.of();
    private int archiveIndex=0;
    private String message="";
    private ReviewGame review;
    private int reviewIndex=0,historyIndex=0;
    private List<java.nio.file.Path> saved=List.of();
    private int reviewView=0;
    private boolean customColors=false,analysisDisplay=false;
    private String autoAnalysisPgn="";
    private java.nio.file.Path reviewArchivePath;
    private String recordedReviewPgn="";
    private List<GameArchive.HistoryEntry> historyEntries=List.of();
    private int historyOffset=0;
    private TextFieldWidget lightField,darkField,highlightField,arrowField;
    private final Board previewBoard=new Board();
    private final Board reviewBoard=new Board(),reviewBefore=new Board();
    private int reviewBoardIndex=-1;
    private final Map<Integer,ChessEngine.Review> reviews=new ConcurrentHashMap<>();
    private Future<?> analysis;
    private volatile String analysisError="";
    private volatile int analysisGeneration=0;
    private record ProfileResult(PublicPlayerProfile profile,List<ChessComPublicApi.PublicGame> games,String error) {}

    public ChessHubScreen(Screen parent, LocalGame game) {
        super(Text.literal("ChessMC"));
        this.parent=parent; this.game=game;
        nextMode=game.mode==LocalGame.Mode.ONLINE?LocalGame.Mode.BOT:game.mode; nextLevel=game.level; nextSide=game.human; nextMinutes=game.minutes;
        for(int i=0;i<BOTS.length;i++)if(BOTS[i].equals(game.botName))botIndex=i;
        flipped=game.mode!=LocalGame.Mode.FRIEND && game.human==Side.BLACK;
        if(ONLINE.state()!=null&&game.mode!=LocalGame.Mode.ONLINE)tab=Tab.ONLINE;
        if(ONLINE.state()!=null&&game.mode==LocalGame.Mode.ONLINE){tab=Tab.PLAY;openedOnline=true;onlinePhase="playing";onlinePly=game.history().size();onlineToken=ONLINE.state().token();onlineOptions=onlineOptions(ONLINE.state());}
    }
    @Override protected void init() {
        username=null;relayField=null;inviteField=null;engineField=null;
        lightField=darkField=highlightField=arrowField=null;
        layoutBoard();
        switch(tab) {
            case HOME -> homeButtons();
            case PLAY -> playButtons();
            case SETUP -> setupButtons();
            case PROFILE -> profileButtons();
            case ONLINE -> onlineButtons();
            case ENGINE -> engineButtons();
            case REVIEW -> reviewButtons();
            case APPEARANCE -> appearanceButtons();
            case PRACTICE -> practiceButtons();
        }
        presenceUiSignature = presenceSignature();
    }
    private String presenceSignature() {
        var presence = ChessMCClient.PRESENCE;
        var data = presence.data();
        StringBuilder key = new StringBuilder(presence.connected() ? "connected" : "offline");
        if (data != null) {
            for (var player : data.players()) key.append("|p:").append(player.id()).append(':').append(player.name());
            for (var invite : data.incoming()) key.append("|i:").append(invite.id()).append(':').append(invite.from());
        }
        return key.toString();
    }
    private void button(String label,int x,int y,int w,Runnable action) {
        addDrawableChild(ButtonWidget.builder(Text.literal(label),b->action.run())
                .dimensions(x,y,Math.max(20,w),20).build());
    }
    private void refresh() {
        if(username!=null) usernameDraft=username.getText();
        if(relayField!=null) relayDraft=relayField.getText();
        if(inviteField!=null)inviteDraft=inviteField.getText();
        clearAndInit();
    }
    private void switchTo(Tab t) {
        if(username!=null) usernameDraft=username.getText();
        game.stopClock(); selected=null; promotion=List.of();arrows.clear();rightStart=null;arrowEnd=null;dragFrom=null;draggingPiece=false;
        if(t!=Tab.PLAY){premoveFrom=premoveTo=null;cancelLive();cancelBot();}
        if(t!=Tab.PRACTICE)cancelPractice();
        if(t!=Tab.REVIEW&&t!=Tab.PLAY)cancelAnalysis();
        if(t!=Tab.APPEARANCE)customColors=false;
        tab=t; message="";
        if(t==Tab.PROFILE)brilliantEntries=BrilliantMoveArchive.list();
        refresh();
        if(t==Tab.REVIEW&&review!=null&&!review.moves().isEmpty())runReview(true);
    }
    private void layoutBoard() {
        int right=Math.max(132,Math.min(300,width*35/100));
        boolean gameView=tab==Tab.PLAY||tab==Tab.PRACTICE;
        cell=Math.max(8,Math.min(100,Math.min((width-right-36)/8,(height-(gameView?110:84))/8)));
        bx=Math.max(22,(width-(cell*8+right+14))/2); by=gameView?62:60;
        panelX=bx+cell*8+14; panelW=Math.max(90,width-panelX-12);
    }
    private void homeButtons() {
        int w=Math.min(252,width-28),x=(width-w)/2,y=Math.max(56,(height-132)/2);
        button("Играть онлайн",x,y,w,()->switchTo(Tab.ONLINE));
        button("Играть с ботом",x,y+25,w,()->openSetup(LocalGame.Mode.BOT));
        button("Вдвоём на одном ПК",x,y+50,w,()->openSetup(LocalGame.Mode.FRIEND));
        button("История и разбор",x,y+75,w,()->switchTo(Tab.REVIEW));
        button("Профиль",x,y+100,w,()->switchTo(Tab.PROFILE));
        button("Настройки анализа",x,y+125,w,()->switchTo(Tab.ENGINE));
    }
    private void openSetup(LocalGame.Mode mode){
        nextMode=mode;if(mode==LocalGame.Mode.BOT)nextLevel=BOT_LEVELS[botIndex];switchTo(Tab.SETUP);
    }
    private void newLocalGame(LocalGame.Mode mode,ChessEngine.Level level,Side side,int minutes,String name){
        if(ONLINE.state()!=null||ONLINE.busy()){message="Сначала выйди из сетевой партии.";return;}
        if(game.finished())GameArchive.store(game);
        automaticRevision=-1;autoAnalysisPgn="";review=null;reviewArchivePath=null;recordedReviewPgn="";reviews.clear();
        cancelBot();cancelLive();cancelAnalysis();arrows.clear();premoveFrom=premoveTo=null;dragFrom=null;draggingPiece=false;
        game.start(mode,level,side,minutes);game.botName=name;game.localName=client.getSession().getUsername();
        viewPly=-1;flipped=mode==LocalGame.Mode.BOT&&side==Side.BLACK;live=false;switchTo(Tab.PLAY);
    }
    private int controlY(){return Math.max(by+50,height-((tab==Tab.PLAY&&game.finished()||tab==Tab.REVIEW)?110:88));}
    private int currentViewPly(){
        int n=game.history().size();return viewPly<0?n:Math.min(viewPly,n);
    }
    private void seekGame(int ply){
        int n=game.history().size();viewPly=ply>=n?-1:Math.max(0,ply);
        selected=null;promotion=List.of();premoveFrom=premoveTo=null;arrows.clear();rightStart=null;arrowEnd=null;dragFrom=null;draggingPiece=false;refresh();
    }
    private void seekPractice(int ply){
        if(variation==null)return;
        variation.seek(ply);resetPracticeTask();selected=null;promotion=List.of();arrows.clear();rightStart=null;arrowEnd=null;dragFrom=null;draggingPiece=false;refresh();
    }
    private void timelineButtons(int count,int at,java.util.function.IntConsumer seek){
        int y=controlY(),w=panelW;
        String[] labels={"|<","<",">",">|"};
        int[] destinations={0,Math.max(0,at-1),Math.min(count,at+1),count};
        for(int i=0;i<4;i++){
            int x=panelX+i*w/4, ww=(i+1)*w/4-i*w/4-2, dest=destinations[i];
            button(labels[i],x,y,ww,()->seek.accept(dest));
        }
    }
    private boolean onlineInProgress(){
        var st=ONLINE.state();
        return st!=null&&(st.phase().equals("waiting")||"*".equals(st.result()))||game.mode==LocalGame.Mode.ONLINE&&!game.finished();
    }
    private void startVariation(String fen,Tab back,boolean flip){startVariation(fen,back,flip,false);}
    private void startVariation(String fen,Tab back,boolean flip,boolean versusBot){
        if(onlineInProgress()){message="Варианты доступны после сетевой партии.";return;}
        if(back==Tab.PLAY&&!game.finished()){message="Заверши партию перед продолжением позиции.";return;}
        cancelPractice();practiceReviews.clear();
        variation=new PositionLine(fen);variationReturn=back;practiceFlip=flip;practiceVsBot=versusBot;
        practiceHuman=variation.board().getSideToMove();if(versusBot)practiceFlip=practiceHuman==Side.BLACK;
        cancelAnalysis();switchTo(Tab.PRACTICE);
    }
    private void continueGamePosition(){continueGamePosition(false);}
    private void continueGamePosition(boolean versusBot){
        var history=game.history();
        startVariation(PositionLine.fenAt(history,game.board.getFen(),currentViewPly()),Tab.PLAY,flipped,versusBot);
    }
    private void cancelPractice(){
        resetPracticeTask();if(practiceBot!=null)practiceBot.cancel(true);practiceBot=null;practiceBotFen="";
    }
    private void resetPracticeTask(){
        if(practiceAnalysis!=null)practiceAnalysis.cancel(true);practiceAnalysis=null;practiceEvaluation=null;practiceKey="";
        if(practiceBot!=null)practiceBot.cancel(true);practiceBot=null;practiceBotFen="";
    }
    private boolean practiceHumanTurn(){return !practiceVsBot||variation.board().getSideToMove()==practiceHuman;}
    private void tickPractice(){
        if(variation==null||onlineInProgress()){cancelPractice();return;}
        if(practiceAnalysis!=null&&practiceAnalysis.isDone()){
            try{var r=practiceAnalysis.get();if(r.cursor()==variation.cursor()){
                if(r.review()!=null)practiceReviews.put(r.cursor()-1,r.review());
                practiceEvaluation=r.position();
            }}catch(Exception ignored){}practiceAnalysis=null;
        }
        int at=variation.cursor();String fen=variation.board().getFen();
        String key=at+"|"+fen;
        if(!key.equals(practiceKey)){
            practiceKey=key;var plies=variation.moves();
            var ply=at>0?plies.get(at-1):null;
            var prior=at>0?practiceReviews.get(at-1):null;
            practiceAnalysis=ANALYSIS_WORK.submit(()->new PracticeResult(at,prior!=null?prior:ply==null?null:ChessEngine.review(ply.before(),ply.move()),ChessEngine.position(fen)));
        }
        if(!practiceVsBot||at!=variation.moves().size()||practiceHumanTurn()||variation.board().isDraw()||variation.board().isMated())return;
        if(practiceBot!=null&&practiceBot.isDone()){
            try{Move m=practiceBot.get();if(m!=null&&fen.equals(practiceBotFen)){playPractice(m);}}catch(Exception ignored){}
            practiceBot=null;practiceBotFen="";
        }else if(practiceBot==null&&practiceAnalysis==null){
            practiceBotFen=fen;var level=nextLevel;
            practiceBot=WORK.submit(()->ChessEngine.choose(fen,level));
        }
    }
    private void playPractice(Move move){
        int at=variation.cursor();
        if(variation.play(move)){practiceReviews.keySet().removeIf(i->i>=at);resetPracticeTask();selected=null;refresh();}
    }
    private void rematch(){
        if(!game.finished())return;
        GameArchive.store(game);
        if(game.mode==LocalGame.Mode.ONLINE){
            var st=ONLINE.state();
            if(st==null){message="Соперник больше не в этой комнате.";return;}
            ONLINE.action("sent".equals(st.rematch())?"cancel_rematch":"rematch");
            message="sent".equals(st.rematch())?"Отменяю запрос…":"Запрос реванша…";
            return;
        }
        newLocalGame(game.mode,game.level,game.human==Side.WHITE?Side.BLACK:Side.WHITE,game.minutes,game.botName);
    }
    private void newGameMenu(){
        if(game.mode==LocalGame.Mode.ONLINE&&ONLINE.state()!=null){
            if(!game.finished()){message="Сначала заверши сетевую партию.";return;}
            newOnlineAfterLeave=true;ONLINE.leave();message="Закрываю завершённую комнату…";return;
        }
        openSetup(game.mode==LocalGame.Mode.FRIEND?LocalGame.Mode.FRIEND:LocalGame.Mode.BOT);
    }
    private void promotionButtons(){ /* drawn over the board in drawPromotionOverlay() */ }
    private void playButtons(){
        int y=controlY(),w=panelW,half=(w-4)/2;
        if(!promotion.isEmpty()){promotionButtons();return;}
        timelineButtons(game.history().size(),currentViewPly(),this::seekGame);
        if(game.finished()){
            var st=ONLINE.state();
            String rem=st==null?"none":st.rematch();
            if(game.mode!=LocalGame.Mode.ONLINE||st!=null)
                button("sent".equals(rem)?"Отменить реванш":"received".equals(rem)?"Принять реванш":"Реванш",panelX,y+22,w,this::rematch);
            button("Новая",panelX,y+44,half,this::newGameMenu);
            button("Итоги",panelX+half+4,y+44,half,()->{
                ensureAutomaticReview();if(review!=null){reviewView=1;switchTo(Tab.REVIEW);}
            });
            button("Продолжить самому",panelX,y+66,w,()->continueGamePosition(false));
            button("Против бота",panelX,y+88,w,()->continueGamePosition(true));
        }else{
            button("Сдаться",panelX,y+22,half,()->{if(game.mode==LocalGame.Mode.ONLINE)ONLINE.action("resign");else{cancelBot();game.resign();refresh();}});
            var st=ONLINE.state();
            if(game.mode==LocalGame.Mode.ONLINE){
                String draw=st==null?"none":st.drawOffer();
                button("received".equals(draw)?"Принять ничью":"sent".equals(draw)?"Ничья ждёт":"Ничья",panelX+half+4,y+22,half,()->{if(!"sent".equals(draw))ONLINE.action("draw");});
            }else if(game.mode==LocalGame.Mode.FRIEND)button("Ничья",panelX+half+4,y+22,half,()->{game.draw();refresh();});
            else button("Подсказки "+(live?"✓":"×"),panelX+half+4,y+22,half,()->{live=!live;cancelLive();refresh();});
            button("Перевернуть",panelX,y+44,half,()->{flipped=!flipped;selected=null;});
            if(game.mode==LocalGame.Mode.ONLINE&&st!=null&&"received".equals(st.drawOffer()))
                button("Отклонить",panelX+half+4,y+44,half,()->ONLINE.action("decline_draw"));
            else if(game.mode==LocalGame.Mode.BOT)button("Отмена",panelX+half+4,y+44,half,()->{cancelBot();cancelLive();game.undo();seekGame(game.history().size());});
            else if(game.mode==LocalGame.Mode.ONLINE)button("Снять премув",panelX+half+4,y+44,half,()->{premoveFrom=premoveTo=null;selected=null;});
        }
    }
    private void practiceButtons(){
        if(variation==null)return;
        if(!promotion.isEmpty()){promotionButtons();return;}
        int y=controlY(),w=panelW,half=(w-4)/2;
        timelineButtons(variation.moves().size(),variation.cursor(),this::seekPractice);
        button("Перевернуть",panelX,y+22,half,()->{practiceFlip=!practiceFlip;selected=null;});
        button(practiceVsBot?"Самому":"С ботом",panelX+half+4,y+22,half,()->{
            resetPracticeTask();practiceVsBot=!practiceVsBot;practiceHuman=variation.board().getSideToMove();selected=null;refresh();
        });
        button("К исходной партии",panelX,y+44,w,()->switchTo(variationReturn));
    }
    private String promotionName(Move move) {
        String n=move.getPromotion().name();
        if(n.endsWith("QUEEN")) return "Ферзь";
        if(n.endsWith("ROOK")) return "Ладья";
        if(n.endsWith("BISHOP")) return "Слон";
        return "Конь";
    }
    private void setupButtons() {
        int w=Math.min(260,width-32), x=(width-w)/2, y=62;
        button(nextMode==LocalGame.Mode.BOT?"Режим: против бота":"Режим: вдвоём",x,y,w,()->{
            nextMode=nextMode==LocalGame.Mode.BOT?LocalGame.Mode.FRIEND:LocalGame.Mode.BOT;if(nextMode==LocalGame.Mode.BOT)nextLevel=BOT_LEVELS[botIndex];refresh();});
        if(nextMode==LocalGame.Mode.BOT)button("Бот: "+BOTS[botIndex]+" • "+nextLevel.elo()+" Elo",x,y+24,w,()->{
            botIndex=(botIndex+1)%BOTS.length;
            nextLevel=BOT_LEVELS[botIndex];refresh();});
        if(nextMode==LocalGame.Mode.BOT)button("Цвет: "+(randomSide?"случайный":nextSide==Side.WHITE?"белые":"чёрные"),x,y+48,w,()->{
            if(randomSide){randomSide=false;nextSide=Side.WHITE;}
            else if(nextSide==Side.WHITE)nextSide=Side.BLACK;
            else randomSide=true;
            refresh();});
        button("Часы: "+(nextMinutes==0?"без времени":nextMinutes+" мин"),x,nextMode==LocalGame.Mode.BOT?y+72:y+24,w,()->{
            nextMinutes=switch(nextMinutes){case 0->1;case 1->3;case 3->5;case 5->10;case 10->15;default->0;};refresh();});
        button("Оформление доски",x,nextMode==LocalGame.Mode.BOT?y+96:y+48,w,()->switchTo(Tab.APPEARANCE));
        button("Начать партию",x,nextMode==LocalGame.Mode.BOT?y+124:y+76,w,()->newLocalGame(nextMode,nextLevel,randomSide?(ThreadLocalRandom.current().nextBoolean()?Side.WHITE:Side.BLACK):nextSide,nextMinutes,BOTS[botIndex]));
    }
    private TextFieldWidget field(String label,String val,int x,int y,int w,int max){
        var f=new TextFieldWidget(textRenderer,x,y,w,20,Text.literal(label));
        f.setMaxLength(max);f.setText(val);addDrawableChild(f);return f;
    }
    private int duelWidth(){return Math.min(430,width-32);}
    private int duelX(){return (width-duelWidth())/2;}
    private int page(int index,int count){return count==0?0:Math.floorMod(index,count);}
    private void onlineButtons(){
        int w=duelWidth(),x=duelX(),half=(w-4)/2;
        var state=ONLINE.state();
        if(state!=null){
            if(state.phase().equals("playing"))button("Открыть доску",x,116,w,()->switchTo(Tab.PLAY));
            else button("Отменить поиск",x,116,w,ONLINE::leave);
            if(!"*".equals(state.result()))button("Закрыть завершённую комнату",x,141,w,ONLINE::leave);
            
            return;
        }
        var presence=ChessMCClient.PRESENCE;
        if(!presence.connected()){
            relayField=field("HTTPS-адрес общего сервера ChessMC",relayDraft,x,82,w,200);
            button("Подключиться к списку игроков",x,107,w,()->{
                relayDraft=relayField.getText().trim();
                try{OnlineClient.endpoint(relayDraft);ThemeConfig.setRelayAddress(relayDraft);}
                catch(Exception e){message="Нужен HTTPS (HTTP разрешён только для localhost)";return;}
                presence.connect(relayDraft,client.getSession().getUsername());
                message="Подключаюсь к игрокам…";
            });
            button("Время: "+timeName(onlineMinutes),x,132,w,this::cycleOnlineTime);
            button("Найти соперника",x,157,w,()->networkStart("queue"));
            return;
        }
        var data=presence.data();
        var players=data==null?List.<Wire.PlayerView>of():data.players();
        var invites=data==null?List.<Wire.IncomingInvite>of():data.incoming();
        if(players.isEmpty()&&!invites.isEmpty())incomingView=true;
        rosterIndex=page(rosterIndex,players.size());inviteIndex=page(inviteIndex,invites.size());
        button(timeName(onlineMinutes),x,72,half,this::cycleOnlineTime);
        button("Отключиться",x+half+4,72,half,()->{presence.disconnect();refresh();});
        button((incomingView?"":"• ")+"Игроки ("+players.size()+")",x,96,half,()->{incomingView=false;refresh();});
        button((incomingView?"• ":"")+"Входящие ("+invites.size()+")",x+half+4,96,half,()->{incomingView=true;refresh();});
        int count=incomingView?invites.size():players.size();
        if(count>1){
            button("<",x+w-46,127,20,()->{if(incomingView)inviteIndex--;else rosterIndex--;refresh();});
            button(">",x+w-23,127,20,()->{if(incomingView)inviteIndex++;else rosterIndex++;refresh();});
        }
        if(incomingView&&!invites.isEmpty()){
            var invite=invites.get(inviteIndex);
            button("Принять",x+6,162,half-6,()->{presence.accept(invite);message="Принимаю вызов…";});
            button("Отклонить",x+half+4,162,half-6,()->{presence.decline(invite);message="Вызов отклонён";});
        }else if(!incomingView&&!players.isEmpty()){
            var player=players.get(rosterIndex);
            button("Вызвать на дуэль",x+6,162,w-12,()->{presence.invite(player,onlineMinutes);message="Отправляю вызов игроку "+player.name()+"…";});
        }
        button("Найти соперника",x,192,w,()->networkStart("queue"));
        if(!presence.error().isBlank())message=presence.error();
    }
    private void cycleOnlineTime(){
        onlineMinutes=switch(onlineMinutes){case 1->3;case 3->5;case 5->10;case 10->15;default->1;};refresh();
    }
    private String timeName(int min){return min+" мин • "+(min==1?"Bullet":min<=5?"Blitz":"Rapid");}
    private void networkStart(String action){
        if(ONLINE.busy()||ONLINE.state()!=null)return;
        if(relayField!=null)relayDraft=relayField.getText().trim();
        if(relayDraft.isBlank())relayDraft=ThemeConfig.relayAddress();
        try{OnlineClient.endpoint(relayDraft);ThemeConfig.setRelayAddress(relayDraft);}
        catch(Exception e){message="Нужен HTTPS (HTTP только localhost)";return;}
        ChessMCClient.PRESENCE.disconnect();
        cancelBot();cancelLive();cancelAnalysis();live=false;openedOnline=false;onlinePly=-1;onlinePhase="";onlineToken="";viewPly=-1;
        ONLINE.start(relayDraft,action,"",client.getSession().getUsername(),onlineMinutes);
        message=action.equals("queue")?"Ищу соперника…":"Соединение…";
    }
    private void engineButtons(){
        int w=Math.min(420,width-32),x=(width-w)/2,y=60;
        if(analysisDisplay){
            button("Значки: "+on(ThemeConfig.badge()),x,y,w,()->{ThemeConfig.toggleBadge();refresh();});
            button("Лучший вариант: "+on(ThemeConfig.bestArrow()),x,y+24,w,()->{ThemeConfig.toggleBestArrow();refresh();});
            button("Шкала оценки: "+on(ThemeConfig.evalBar()),x,y+48,w,()->{ThemeConfig.toggleEvalBar();refresh();});
            button("Язык: "+(ThemeConfig.russian()?"Русский":"English"),x,y+72,w,()->{ThemeConfig.toggleLanguage();refresh();});
            button("Назад к движку",x,y+102,w,()->{analysisDisplay=false;refresh();});return;
        }
        engineField=field("Путь к Stockfish",ThemeConfig.enginePath(),x,82,w,500);
        int half=(w-4)/2;
        button("Сохранить путь",x,106,half,()->{ThemeConfig.setEnginePath(engineField.getText());invalidateReviews();message="Путь сохранён.";});
        button("Встроенный",x+half+4,106,half,()->{ThemeConfig.setEnginePath("");invalidateReviews();refresh();});
        button("Сила: "+ThemeConfig.analysis().strength().label,x,130,w,()->{ThemeConfig.setAnalysis(ThemeConfig.analysis().nextStrength());invalidateReviews();refresh();});
        button("MultiPV: "+ThemeConfig.analysis().multiPv(),x,154,w,()->{ThemeConfig.setAnalysis(ThemeConfig.analysis().nextMultiPv());invalidateReviews();refresh();});
        button("Показ оценок",x,178,w,()->{analysisDisplay=true;refresh();});
    }
    private void invalidateReviews(){cancelLive();cancelAnalysis();cancelPractice();ChessEngine.clearReviewCache();reviews.clear();automaticRevision=-1;analysisError="";}
    private static String on(boolean b){return b?"ВКЛ":"ВЫКЛ";}
    private void appearanceButtons(){
        int x=panelX,w=panelW,y=60;var a=ThemeConfig.appearance();
        if(!customColors){
            button("Фигуры: "+a.style().displayName(),x,y,w,()->{ThemeConfig.setAppearance(a.nextStyle());refresh();});
            button("Доска: "+a.palette().label,x,y+22,w,()->{ThemeConfig.setAppearance(a.nextPalette());refresh();});
            button("Размер: "+a.scale()+"%",x,y+44,w,()->{ThemeConfig.setAppearance(a.nextScale());refresh();});
            button("Координаты: "+on(a.coordinates()),x,y+66,w,()->{ThemeConfig.setAppearance(a.toggleCoordinates());refresh();});
            button("Легальные: "+on(a.legalDots()),x,y+88,w,()->{ThemeConfig.setAppearance(a.toggleDots());refresh();});
            button("Свои цвета",x,y+110,w,()->{customColors=true;refresh();});
            button("По умолчанию",x,y+132,w,()->{ThemeConfig.setAppearance(BoardAppearance.defaults());refresh();});return;
        }
        lightField=field("Светлая",BoardAppearance.hex(a.light()),x,y+10,w,7);
        darkField=field("Тёмная",BoardAppearance.hex(a.dark()),x,y+43,w,7);
        highlightField=field("Подсветка",BoardAppearance.hex(a.highlight()),x,y+76,w,7);
        arrowField=field("Стрелки",BoardAppearance.hex(a.arrow()),x,y+109,w,7);
        int half=(w-4)/2;
        button("Применить",x,y+132,half,()->{
            try{ThemeConfig.setAppearance(readAppearance());customColors=false;message="Цвета сохранены";refresh();}
            catch(IllegalArgumentException e){message="Формат цвета #RRGGBB";}
        });
        button("Назад",x+half+4,y+132,half,()->{customColors=false;refresh();});
    }
    private BoardAppearance readAppearance(){
        return ThemeConfig.appearance().custom(BoardAppearance.parse(lightField.getText()),BoardAppearance.parse(darkField.getText()),
                BoardAppearance.parse(highlightField.getText()),BoardAppearance.parse(arrowField.getText()));
    }
    private void drawAppearance(DrawContext c){
        BoardAppearance a=ThemeConfig.appearance();
        if(customColors&&lightField!=null)try{a=readAppearance();}catch(IllegalArgumentException ignored){}
        drawBoard(c,previewBoard,false,null,Square.D2,Set.of(Square.D3,Square.D4),a);
        drawArrow(c,new Arrow(Square.G1,Square.F3),false,a.arrow());
        if(customColors){
            line(c,"Светлая клетка",panelX,60,MUTED);line(c,"Тёмная клетка",panelX,93,MUTED);
            line(c,"Подсветка",panelX,126,MUTED);line(c,"Стрелки",panelX,159,MUTED);
        }
    }
    private String onlineOptions(Wire.State st){return st==null?"":st.rematch()+"/"+st.drawOffer();}
    private void pollOnline(){
        if(!ONLINE.tick())return;
        var st=ONLINE.state();
        if(st==null){
            if(!ONLINE.error().isBlank())message=ONLINE.error();
            boolean hadSession=!onlineToken.isEmpty()||!onlinePhase.isEmpty();
            onlineToken="";onlinePhase="";onlineOptions="";
            if(game.mode==LocalGame.Mode.ONLINE&&!game.finished())game.finish("1/2-1/2","Сессия закрыта");
            if(newOnlineAfterLeave){newOnlineAfterLeave=false;switchTo(Tab.ONLINE);return;}
            if(hadSession){
                if(tab==Tab.PLAY&&game.finished())refresh();
                else if(tab==Tab.ONLINE)refresh();
            }
            return;
        }
        if(!ONLINE.error().isBlank())message=ONLINE.error();
        if(st.phase().equals("waiting")){
            if(!onlinePhase.equals("waiting")){onlinePhase="waiting";onlineToken=st.token();if(tab==Tab.ONLINE)refresh();}
            return;
        }
        if(st.phase().equals("playing")){
            boolean fresh=!st.token().equals(onlineToken)||!onlinePhase.equals("playing");
            boolean changed=onlinePly!=st.moves().size()||fresh||!onlineOptions(st).equals(onlineOptions);
            boolean wasFinished=game.finished();
            if(fresh){
                if(wasFinished)GameArchive.store(game);
                cancelBot();cancelLive();cancelAnalysis();arrows.clear();premoveFrom=premoveTo=null;dragFrom=null;draggingPiece=false;
                automaticRevision=-1;autoAnalysisPgn="";review=null;reviewArchivePath=null;recordedReviewPgn="";reviews.clear();
                game.start(LocalGame.Mode.ONLINE,ChessEngine.Level.MEDIUM,Side.valueOf(st.color()),st.minutes());
                flipped=game.human==Side.BLACK;viewPly=-1;openedOnline=true;
            }
            game.syncOnline(st);onlinePly=st.moves().size();onlinePhase="playing";onlineToken=st.token();onlineOptions=onlineOptions(st);
            if(fresh){switchTo(Tab.PLAY);}
            else if(tab==Tab.PLAY&&(changed||wasFinished!=game.finished()))refresh();
            if(tab==Tab.PLAY)tryPremove();
        }
    }
    private void drawOnline(DrawContext c){
        int w=duelWidth(),x=duelX();
        var state=ONLINE.state();
        if(state!=null){
            line(c,state.phase().equals("playing")?"ДУЭЛЬ НАЧАЛАСЬ":"ОЖИДАНИЕ СОПЕРНИКА",x,62,ACCENT);
            BlockAvatar.draw(c,state.white(),x,78,20);
            line(c,state.white()+"  vs  "+state.black(),x+25,81,WHITE);
            line(c,"Контроль времени: "+timeName(state.minutes()),x,102,MUTED);
            return;
        }
        var presence=ChessMCClient.PRESENCE;
        if(!presence.connected()){
            line(c,"ДУЭЛИ С ДРУЗЬЯМИ",x,63,ACCENT);
            if(height>=232)c.drawWrappedTextWithShadow(textRenderer,Text.literal("Один HTTPS-адрес для всей группы. Вызовы приходят как уведомления Minecraft."),x,182,w,MUTED);
            if(!presence.error().isBlank())line(c,presence.error(),x,height-32,0xFFFFB36B);
            return;
        }
        var data=presence.data();
        var players=data==null?List.<Wire.PlayerView>of():data.players();
        var invites=data==null?List.<Wire.IncomingInvite>of():data.incoming();
        line(c,"В СЕТИ · "+client.getSession().getUsername(),x,59,0xFFA2DB85);
        c.fill(x,120,x+w,187,0xFF323537);
        c.fill(x,120,x+2,187,incomingView?ACCENT:0xFFB5CD9D);
        int count=incomingView?invites.size():players.size();
        if(count==0){
            line(c,incomingView?"Нет входящих вызовов":"Пока никого нет в сети",x+10,133,WHITE);
            line(c,incomingView?"Приглашения появятся здесь":"Подключите друзей к тому же relay",x+10,147,MUTED);
            return;
        }
        int index=page(incomingView?inviteIndex:rosterIndex,count);
        String name=incomingView?invites.get(index).from():players.get(index).name();
        String status=incomingView?timeName(invites.get(index).minutes())+" · вызов":"Онлайн · "+timeName(onlineMinutes);
        BlockAvatar.draw(c,name,x+7,126,28);
        int max=w-45-(count>1?51:0);
        c.drawTextWithShadow(textRenderer,trim(name,max),x+42,127,WHITE);
        c.drawTextWithShadow(textRenderer,trim(status,max),x+42,141,MUTED);
        if(count>1)c.drawTextWithShadow(textRenderer,(index+1)+"/"+count,x+w-46,149,MUTED);
    }

    private void drawNavigation(DrawContext c) {
        String[] labels={"Главная","Партия","Дуэль","Разбор","Профиль"};
        Tab[] tabs={Tab.HOME,Tab.PLAY,Tab.ONLINE,Tab.REVIEW,Tab.PROFILE};
        int gap=4,navW=Math.max(1,(width-20-gap*4)/5),y=23;
        c.fill(10,y+21,width-10,y+22,0xFF45484A);
        for(int i=0;i<labels.length;i++){
            int x=10+i*(navW+gap);boolean active=tab==tabs[i]||(tab==Tab.PRACTICE&&tabs[i]==variationReturn);
            if(active)c.fill(x,y+20,x+navW,y+22,ACCENT);
            c.drawCenteredTextWithShadow(textRenderer,labels[i],x+navW/2,y+6,active?WHITE:MUTED);
        }
    }
    private void drawHome(DrawContext c){ }
    private void drawEngine(DrawContext c){
        if(analysisDisplay)return;
        int w=Math.min(420,width-32),x=(width-w)/2;
        line(c,"Абсолютный путь к Stockfish (необязательно)",x,69,MUTED);
        var st=ThemeConfig.analysis().strength();
        if(height>=224)line(c,"Цель d"+st.depth+" / "+(st.millis/1000.0)+" c за поиск; глубина может быть ниже.",x,203,MUTED);
    }
    private void cancelLive(){if(liveTask!=null)liveTask.cancel(true);liveTask=null;liveIndex=-1;liveCompletedIndex=-1;liveResult=null;}
    private void tickLive(){
        if(!live||game.mode!=LocalGame.Mode.BOT||game.history().isEmpty())return;
        if(liveTask!=null&&liveTask.isDone()){
            try{liveResult=liveTask.get();liveCompletedIndex=liveIndex;}catch(Exception ignored){}liveTask=null;
        }
        var hist=game.history();int n=hist.size()-1;
        String side=game.human==Side.WHITE?"w":"b";
        while(n>=0&&!hist.get(n).before().split(" ")[1].equals(side))n--;
        if(n>=0&&n!=liveIndex&&liveTask==null){liveIndex=n;var p=hist.get(n);liveTask=ANALYSIS_WORK.submit(()->ChessEngine.review(p.before(),p.move()));}
    }
    private void profileButtons() {
        int x=16, fieldW=Math.max(80,width-185);
        username=new TextFieldWidget(textRenderer,x,68,fieldW,20,Text.literal("Публичный ник"));
        username.setMaxLength(25); username.setText(usernameDraft); addDrawableChild(username);
        button("Загрузить",x+fieldW+5,68,96,this::fetchProfile);
        button("Сброс",x+fieldW+105,68,52,()->{
            if(profileTask!=null)profileTask.cancel(true);profileTask=null;
            profile=null;archive=List.of();username.setText("");usernameDraft="";ThemeConfig.setPublicUsername("");message="Ник удалён";refresh();
        });
        if(!archive.isEmpty()) {
            int y=height-49;
            button("<",16,y,32,()->archiveIndex=Math.floorMod(archiveIndex-1,archive.size()));
            button(">",52,y,32,()->archiveIndex=(archiveIndex+1)%archive.size());
            button("Открыть партию",90,y,width-106,()->{
                var item=archive.get(archiveIndex);
                try {loadReview(ReviewGame.parse(item.pgn(),item.white()+" — "+item.black()));switchTo(Tab.REVIEW);}
                catch(RuntimeException e){message="Не удалось прочитать PGN: "+safeError(e);}
            });
        }
    }
    private void fetchProfile() {
        if(profileTask!=null) return;
        usernameDraft=username.getText().trim(); String nick=usernameDraft;
        message="Загрузка публичных данных…"; profile=null; archive=List.of(); refresh();
        profileTask=WORK.submit(()->{
            PublicPlayerProfile p=ChessComPublicApi.fetchProfile(nick);
            try {return new ProfileResult(p,ChessComPublicApi.fetchRecentGames(nick),"");}
            catch(Exception e){return new ProfileResult(p,List.of(),"Архив недоступен: "+safeError(e));}
        });
    }
    private void pollProfile() {
        if(profileTask==null||!profileTask.isDone())return;
        try { var r=profileTask.get(); profile=r.profile;archive=r.games;archiveIndex=0;ThemeConfig.setPublicUsername(profile.username());
            message=r.error.isBlank()?"Публичные данные загружены":r.error;
        } catch(Exception e) { message="Ошибка: "+safeError(e); }
        profileTask=null;
        if(tab==Tab.PROFILE)refresh();
    }
    private void reviewButtons() {
        if(review==null) {
            button("Вставить запись партии",16,62,width-32,this::importPgn);
            if(game.finished()&&!game.history().isEmpty())button("Последняя партия",16,86,width-32,()->openReview(ReviewGame.local(game)));
            historyEntries=GameArchive.entries();
            int visible=historyVisibleRows();
            if(historyEntries.size()>visible){
                button("‹",16,height-47,26,()->{historyOffset=Math.max(0,historyOffset-visible);refresh();});
                button("›",46,height-47,26,()->{historyOffset=Math.min(Math.max(0,historyEntries.size()-visible),historyOffset+visible);refresh();});
            }
            return;
        }
        if(reviewView==1){
            int w=(width-36)/2;
            button("К разбору",16,height-32,w,()->{reviewView=0;refresh();});
            button("История",20+w,height-32,w,()->{cancelAnalysis();review=null;reviewView=0;historyOffset=0;refresh();});
            return;
        }
        int y=controlY(),w=panelW,half=(w-4)/2;
        timelineButtons(review.moves().size(),reviewInitial?0:reviewIndex+1,this::seekReviewPly);
        button("Продолжить самому",panelX,y+22,w,()->startVariation(reviewPositionFen(),Tab.REVIEW,false,false));
        button("Против бота",panelX,y+44,w,()->startVariation(reviewPositionFen(),Tab.REVIEW,false,true));
        button(reviewView==1?"Доска":"Итоги",panelX,y+66,half,()->{reviewView=1-reviewView;showBestBefore=false;refresh();});
        button(showBestBefore?"Сыгранный":"Лучший ход",panelX+half+4,y+66,half,()->{reviewView=0;showBestBefore=!showBestBefore;reviewInitial=false;refresh();});
        button("История",panelX,y+88,half,()->{cancelAnalysis();review=null;reviewView=0;historyOffset=0;refresh();});
        button("Копировать PGN",panelX+half+4,y+88,half,()->{client.keyboard.setClipboard(review.pgn());message="Запись партии скопирована";});
    }
    private String reviewPositionFen(){
        var ply=review.moves().get(reviewIndex);return showBestBefore||reviewInitial?ply.before():ply.after();
    }
    private int historyVisibleRows(){return Math.max(1,Math.min(8,(height-199)/34));}
    private void seekReviewPly(int ply){
        if(review==null||review.moves().isEmpty())return;
        reviewIndex=Math.max(0,Math.min(review.moves().size()-1,ply==0?0:ply-1));reviewInitial=ply==0;showBestBefore=reviewInitial;
        reviewBoardIndex=-1;refresh();
    }
    private void drawHistory(DrawContext c){
        line(c,"История партий",16,122,WHITE);
        int visible=historyVisibleRows(),top=142;
        if(historyEntries.isEmpty()){
            line(c,"Завершённые партии появятся здесь.",16,146,MUTED);return;
        }
        historyOffset=Math.max(0,Math.min(historyOffset,Math.max(0,historyEntries.size()-visible)));
        for(int row=0;row<visible;row++){
            int idx=historyOffset+row;if(idx>=historyEntries.size())break;
            var e=historyEntries.get(idx);int y=top+row*34;
            c.fill(16,y,width-16,y+30,row%2==0?0xFF2B2E31:0xFF25282A);
            String result=e.localResult();
            int resultColor=result.equals("+")?0xFF9DCB77:result.equals("−")?0xFFE47D70:0xFFB7B9B8;
            drawModeIcon(c,e.minutes(),21,y+5);
            BlockAvatar.draw(c,e.opponent(),44,y+5,19);
            c.drawTextWithShadow(textRenderer,trim(e.opponent(),width-200),68,y+4,WHITE);
            String date=java.time.Instant.ofEpochMilli(e.timestamp()).atZone(java.time.ZoneId.systemDefault()).toLocalDate().toString();
            String time=e.minutes()<0?"?":e.minutes()==0?"без часов":timeName(e.minutes());
            c.drawTextWithShadow(textRenderer,trim(date+" · "+time,width-160),68,y+16,MUTED);
            String a=e.human().equals("WHITE")?accuracyText(e.whiteAccuracy()):e.human().equals("BLACK")?accuracyText(e.blackAccuracy()):accuracyText(e.whiteAccuracy())+"/"+accuracyText(e.blackAccuracy());
            c.drawTextWithShadow(textRenderer,a,width-textRenderer.getWidth(a)-22,y+10,WHITE);
            int rx=width-22-textRenderer.getWidth(a)-34;c.fill(rx,y+4,rx+26,y+24,0xFF34383A);
            c.drawCenteredTextWithShadow(textRenderer,result,rx+13,y+10,resultColor);
        }
        if(historyEntries.size()>visible)line(c,(historyOffset+1)+"–"+Math.min(historyOffset+visible,historyEntries.size())+" из "+historyEntries.size(),82,height-41,MUTED);
        line(c,"PGN — текстовая запись партии. Вставь её кнопкой выше.",16,height-18,MUTED);
    }
    private void drawModeIcon(DrawContext c,int min,int x,int y){
        int color=min<=2&&min>0?0xFFD8C27C:min<=5&&min>0?0xFFE9B953:0xFF8BBDA4;
        c.fill(x,y,x+18,y+18,0xFF3C4347);
        if(min<=0){c.drawCenteredTextWithShadow(textRenderer,min==0?"∞":"?",x+9,y+5,color);return;}
        if(min<=2){ // fast projectile, distinct pixel-art symbol
            c.fill(x+5,y+5,x+12,y+9,color);c.fill(x+3,y+9,x+10,y+13,color);c.fill(x+12,y+6,x+15,y+8,color);
        }else if(min<=5){
            c.fill(x+8,y+2,x+13,y+8,color);c.fill(x+5,y+7,x+12,y+11,color);c.fill(x+6,y+10,x+9,y+16,color);
        }else{
            c.fill(x+7,y+2,x+11,y+4,color);c.fill(x+4,y+5,x+14,y+15,color);c.fill(x+6,y+7,x+12,y+13,0xFF3C4347);c.fill(x+8,y+7,x+10,y+11,color);
        }
    }
    private boolean clickHistoryList(Click click){
        if(tab!=Tab.REVIEW||review!=null||click.button()!=0||click.y()<142||click.y()>=142+historyVisibleRows()*34)return false;
        int row=(int)(click.y()-142)/34;if(row<0||row>=historyVisibleRows())return false;
        int idx=historyOffset+row;if(idx<0||idx>=historyEntries.size())return false;
        try{openReview(GameArchive.open(historyEntries.get(idx).file()));}
        catch(Exception e){message="Не удалось открыть партию";}
        return true;
    }
    private void importPgn() {
        try {openReview(ReviewGame.parse(client.keyboard.getClipboard(),"Импорт PGN"));message="PGN загружен; автоматический анализ запущен";}
        catch(RuntimeException e){message="Не удалось прочитать PGN: "+safeError(e);}
    }
    private void loadReview(ReviewGame data) {
        cancelAnalysis(); reviews.clear(); showBestBefore=false;reviewInitial=false;review=data; reviewView=0; reviewIndex=0; reviewBoardIndex=-1; analysisError="";
        reviewArchivePath=GameArchive.findByPgn(data.pgn());recordedReviewPgn="";
        if(reviewArchivePath!=null)reviews.putAll(GameArchive.loadReviews(reviewArchivePath,data.moves().size()));
    }
    /** Opens a review and immediately starts analysing every ply in the background. */
    private void openReview(ReviewGame data) {
        loadReview(data);
        switchTo(Tab.REVIEW);
        if (review != null && !review.moves().isEmpty()) runReview(true);
    }
    private void navigateReview(int delta) {
        if (review == null || review.moves().isEmpty()) return;
        reviewIndex = Math.max(0, Math.min(review.moves().size()-1, reviewIndex+delta));
        if (!reviews.containsKey(reviewIndex) && (analysis == null || analysis.isDone())) runReview(false);
    }
    private void cancelAnalysis() {
        analysisGeneration++;
        if(analysis!=null){analysis.cancel(true);analysis=null;}
    }
    private void runReview(boolean all) {
        if(review==null||reviews.size()==review.moves().size()||analysis!=null&&!analysis.isDone())return;
        if((game.mode==LocalGame.Mode.ONLINE&&!game.finished())||ONLINE.state()!=null&&ONLINE.state().phase().equals("waiting")){message="Разбор доступен после сетевой партии.";return;}
        var plies=review.moves(); int from=all?0:reviewIndex, to=all?plies.size():reviewIndex+1;
        int generation=++analysisGeneration;int priorityIndex=reviewIndex; analysisError="";
        analysis=ANALYSIS_WORK.submit(()->{
            try (ChessEngine.Reviewer reviewer=new ChessEngine.Reviewer()) {
                int priority=all?Math.max(from,Math.min(to-1,priorityIndex)):from;
                for(int step=-1;step<to-from;step++){
                    int i=step<0?priority:from+step;
                    if(step>=0&&i==priority)continue;
                    if(Thread.currentThread().isInterrupted()||generation!=analysisGeneration)return;
                    if(reviews.containsKey(i))continue;
                    var ply=plies.get(i);var r=reviewer.review(ply.before(),ply.move());
                    if(generation==analysisGeneration)reviews.put(i,r);
                }
            } catch(CancellationException ignored){} catch(Exception e){if(generation==analysisGeneration)analysisError=safeError(e);}
        });
        refresh();
    }
    private void cancelBot() {if(bot!=null){bot.cancel(true);bot=null;}botFen=null;}
    private void tickGame() {
        boolean wasFinished=game.finished();
        game.tick();
        if(game.finished()){
            cancelBot();
            if(!wasFinished)refresh();
            return;
        }
        if(!game.botTurn()){tryPremove();return;}
        if(bot!=null&&bot.isDone()) {
            try{
                Move m=bot.get();
                if(m!=null&&Objects.equals(botFen,game.board.getFen()))game.play(m);
            } catch(Exception e){message="Бот не смог рассчитать ход: "+safeError(e);if(!game.board.legalMoves().isEmpty())game.play(game.board.legalMoves().getFirst());}
            bot=null;botFen=null;
            tryPremove();
            refresh();
        } else if(bot==null) {
            botFen=game.board.getFen();String fen=botFen;var level=game.level;
            bot=WORK.submit(()->ChessEngine.choose(fen,level));
        }
    }
    private void ensureAutomaticReview(){
        if(!game.finished()||game.history().isEmpty())return;
        if(automaticRevision!=game.revision()||review==null||!review.moves().equals(game.history())){
            automaticRevision=game.revision();autoAnalysisPgn=game.pgn();
            java.nio.file.Path saved=GameArchive.store(game);
            loadReview(ReviewGame.local(game));reviewArchivePath=saved;
            reviewIndex=Math.max(0,review.moves().size()-1);
        }
        if(reviews.size()<review.moves().size()&&analysis==null&&analysisError.isBlank())runReview(true);
    }
    private void saveAutomaticBrilliants(){
        if(review==null||reviewArchivePath==null||recordedReviewPgn.equals(review.pgn()))return;
        if(reviews.size()<review.moves().size())return;
        GameArchive.storeReviews(reviewArchivePath,reviews,review.moves().size());
        GameArchive.storeAccuracy(reviewArchivePath,ChessAccuracy.percentage(review.moves(),reviews,Side.WHITE),ChessAccuracy.percentage(review.moves(),reviews,Side.BLACK));
        BrilliantMoveArchive.record(review,reviews,reviewArchivePath);
        if(tab==Tab.PROFILE)brilliantEntries=BrilliantMoveArchive.list();
        recordedReviewPgn=review.pgn();
    }
    @Override public void tick(){
        super.tick();pollProfile();pollOnline();
        if(tab==Tab.ONLINE) {
            String nextPresenceSignature=presenceSignature();
            if(!nextPresenceSignature.equals(presenceUiSignature)) {
                presenceUiSignature=nextPresenceSignature;
                refresh();
            }
        }
        if(analysis!=null&&analysis.isDone()){analysis=null;if(tab==Tab.REVIEW)refresh();}
        if(tab==Tab.PLAY){if(game.mode!=LocalGame.Mode.ONLINE)tickGame();if(game.finished())cancelLive();else tickLive();}
        if(tab==Tab.PLAY&&game.finished())ensureAutomaticReview();
        if(tab==Tab.PRACTICE)tickPractice();
        if(onlineInProgress()&&analysis!=null)cancelAnalysis();
        saveAutomaticBrilliants();
    }
    @Override public void render(DrawContext c,int mx,int my,float delta) {
        c.fill(0,0,width,height,BG);
        c.drawCenteredTextWithShadow(textRenderer,"ChessMC",width/2,8,WHITE);
        drawNavigation(c);
        if(tab==Tab.HOME) drawHome(c);
        else if(tab==Tab.PLAY) drawPlay(c);
        else if(tab==Tab.PRACTICE) drawPractice(c);
        else if(tab==Tab.SETUP) {
            if(height>225)c.drawCenteredTextWithShadow(textRenderer,"Локальная игра • без аккаунта",width/2,height-20,MUTED);
        } else if(tab==Tab.PROFILE) drawProfile(c);
        else if(tab==Tab.ONLINE)drawOnline(c);
        else if(tab==Tab.ENGINE)drawEngine(c);
        else if(tab==Tab.APPEARANCE)drawAppearance(c);
        else drawReview(c);
        if(!message.isBlank()) c.drawTextWithShadow(textRenderer,trim(message,width-26),13,height-18,ACCENT);
        super.render(c,mx,my,delta);
    }
    private Board viewedGameBoard(){
        if(viewPly<0)return game.board;
        String fen=PositionLine.fenAt(game.history(),game.board.getFen(),currentViewPly());
        if(!fen.equals(historyFen)){historyBoard.loadFromFen(fen);historyFen=fen;}
        return historyBoard;
    }
    private String nameOf(Side side){
        if(game.mode==LocalGame.Mode.ONLINE)return game.onlineName(side);
        if(game.mode==LocalGame.Mode.FRIEND)return side==Side.WHITE?"Белые":"Чёрные";
        if(game.mode==LocalGame.Mode.BOT&&game.human!=side)return game.botName;
        return client.getSession().getUsername();
    }
    private void drawPlayer(DrawContext c,Side side,int y){
        String name=nameOf(side),time=clock(side);
        if(game.mode==LocalGame.Mode.BOT&&side!=game.human)name+=" ("+game.level.elo()+")";
        int size=13,bw=cell*8,tw=textRenderer.getWidth(time)+7;
        BlockAvatar.draw(c,name,bx,y,size);
        c.drawTextWithShadow(textRenderer,trim(name,bw-size-tw-8),bx+size+4,y+3,WHITE);
        c.fill(bx+bw-tw,y,bx+bw,y+14,game.board.getSideToMove()==side&&!game.finished()?0xFF515653:0xFF303335);
        c.drawTextWithShadow(textRenderer,time,bx+bw-textRenderer.getWidth(time)-3,y+3,WHITE);
    }
    private static int piecePoints(Piece p){
        if(p==Piece.NONE)return 0;
        return switch(p.name().substring(p.name().indexOf('_')+1)){case "PAWN"->1;case "KNIGHT","BISHOP"->3;case "ROOK"->5;case "QUEEN"->9;default->0;};
    }
    private int material(Board board,Side side){
        int total=0;for(Square square:Square.values())if(square!=Square.NONE){Piece p=board.getPiece(square);if(p!=Piece.NONE&&p.name().startsWith(side.name()))total+=piecePoints(p);}return total;
    }
    private List<Piece> capturedPieces(Side by){
        var hist=game.history();
        if(captureHistory!=hist){captureHistory=hist;captureCache.clear();}
        if(captureCache.containsKey(by))return captureCache.get(by);
        List<Piece> out=new ArrayList<>();
        for(LocalGame.Ply ply:hist){
            Board before=new Board();before.loadFromFen(ply.before());
            if(before.getSideToMove()!=by)continue;
            Move move=ply.move();Piece taken=before.getPiece(move.getTo());
            if(taken==Piece.NONE){Piece moving=before.getPiece(move.getFrom());if(moving.name().endsWith("PAWN")&&move.getFrom().ordinal()%8!=move.getTo().ordinal()%8){
                int idx=move.getTo().ordinal()+(by==Side.WHITE?-8:8);if(idx>=0&&idx<64)taken=before.getPiece(Square.values()[idx]);
            }}
            if(taken!=Piece.NONE)out.add(taken);
        }
        captureCache.put(by,List.copyOf(out));return out;
    }
    private void drawCapturedRow(DrawContext c,Side side,int y){
        List<Piece> captured=capturedPieces(side);String label=side==Side.WHITE?"Белые взяли":"Чёрные взяли";
        c.drawTextWithShadow(textRenderer,label,panelX,y,MUTED);
        int x=panelX+textRenderer.getWidth(label)+5;
        for(Piece p:captured){PieceArt.draw(c,p,x,y-4,12,ThemeConfig.appearance().style(),100);x+=12;if(x>panelX+panelW-18)break;}
        int score=captured.stream().mapToInt(ChessHubScreen::piecePoints).sum();
        if(score>0)c.drawTextWithShadow(textRenderer,"+"+score,x+2,y,ACCENT);
    }
    private String accuracyText(double value){return value==-2?"—":value<0?"…":String.format(Locale.ROOT,"%.1f",value);}
    private void drawGameSummary(DrawContext c){
        String outcome=switch(game.result()){case "1-0"->"Победа белых";case "0-1"->"Победа чёрных";case "1/2-1/2"->"Ничья";default->game.result();};
        line(c,"ИТОГ · "+outcome+" · "+game.reason(),panelX,by,ACCENT);
        var data=review!=null&&review.moves().equals(game.history())?reviews:Map.<Integer,ChessEngine.Review>of();
        double white=ChessAccuracy.percentage(game.history(),data,Side.WHITE),black=ChessAccuracy.percentage(game.history(),data,Side.BLACK);
        line(c,"Точность ChessMC  Б: "+accuracyText(white)+"  Ч: "+accuracyText(black),panelX,by+14,WHITE);
        drawCapturedRow(c,Side.WHITE,by+29);drawCapturedRow(c,Side.BLACK,by+43);
        int delta=material(game.board,Side.WHITE)-material(game.board,Side.BLACK);
        String material=delta==0?"По материалу — равно":"По материалу впереди: "+(delta>0?"Белые +":"Чёрные +")+Math.abs(delta)+" оч.";
        line(c,material,panelX,by+57,MUTED);
    }
    private void drawPlay(DrawContext c) {
        var hist=game.history();int at=currentViewPly();
        Move last=at==0?null:hist.get(at-1).move();
        Board board=viewedGameBoard();
        Set<Square> legal=viewPly<0&&selected!=null&&game.humanTurn()?selectedLegal(board,selected):Set.of();
        drawBoard(c,board,flipped,last,viewPly<0?selected:null,legal);
        boolean sameReview=review!=null&&review.moves().equals(hist);
        if(game.finished()&&at==hist.size())drawEndBadges(c,board,flipped,game.result());
        if(game.finished()&&sameReview&&at>0&&ThemeConfig.evalBar()){
            var r=reviews.get(at-1);if(r!=null)drawEvalBar(c,hist.get(at-1).before().split(" ")[1].equals("w")?r.score():-r.score(),flipped);
        }
        drawPlayer(c,flipped?Side.WHITE:Side.BLACK,by-16);
        drawPlayer(c,flipped?Side.BLACK:Side.WHITE,by+cell*8+13);
        String status=game.finished()?game.reason()+" "+game.result():game.botTurn()?"Ход бота":game.board.isKingAttacked()?"Шах":"Ход "+(game.board.getSideToMove()==Side.WHITE?"белых":"чёрных");
        var st=ONLINE.state();
        if(game.finished()&&st!=null&&"received".equals(st.rematch()))status="Предложен реванш";
        else if(game.finished()&&st!=null&&"sent".equals(st.rematch()))status="Ждём реванш";
        else if(viewPly>=0&&at<hist.size())status="Просмотр • "+at+"/"+hist.size();
        else if(!game.finished()&&live&&viewPly<0&&game.mode==LocalGame.Mode.BOT&&liveResult!=null)status=ThemeConfig.russian()?liveResult.category().russian:liveResult.category().label;
        if(!game.finished())c.drawTextWithShadow(textRenderer,trim(status,panelW),panelX,by,ACCENT);
        if(!promotion.isEmpty()){drawPromotionOverlay(c);return;}
        if(game.finished())drawGameSummary(c);
        drawMoveList(c,hist,at);
        if(live&&viewPly<0&&game.mode==LocalGame.Mode.BOT&&liveResult!=null){
            var r=liveResult;
            if(ThemeConfig.badge()&&liveCompletedIndex>=0&&liveCompletedIndex<hist.size()&&hist.size()-liveCompletedIndex<=2)
                moveBadge(c,hist.get(liveCompletedIndex).move().getTo(),flipped,r.category());
            if(ThemeConfig.evalBar()&&liveCompletedIndex>=0&&liveCompletedIndex==hist.size()-1)drawEvalBar(c,game.human==Side.WHITE?r.score():-r.score(),flipped);
        }
    }
    private void drawPractice(DrawContext c){
        if(variation==null)return;
        var hist=variation.moves();int at=variation.cursor();Board board=variation.board();
        Set<Square> legal=selected!=null&&practiceHumanTurn()?selectedLegal(board,selected):Set.of();
        drawBoard(c,board,practiceFlip,at==0?null:hist.get(at-1).move(),selected,legal);
        String status=board.isMated()?"Мат":board.isStaleMate()?"Пат":board.isDraw()?"Ничья":board.getSideToMove()==Side.WHITE?"Ход белых":"Ход чёрных";
        line(c,practiceVsBot?"Тренировка с ботом":"Самостоятельный вариант",bx,by-14,MUTED);
        line(c,status,panelX,by,ACCENT);
        var r=practiceReviews.get(at-1);
        if(r!=null&&ThemeConfig.badge()&&at>0)moveBadge(c,hist.get(at-1).move().getTo(),practiceFlip,r.category());
        if(board.isMated())drawEndBadges(c,board,practiceFlip,board.getSideToMove()==Side.WHITE?"0-1":"1-0");
        else if(board.isDraw()||board.isStaleMate())drawEndBadges(c,board,practiceFlip,"1/2-1/2");
        if(practiceEvaluation!=null){
            if(ThemeConfig.evalBar())drawEvalBar(c,practiceEvaluation.whiteCp(),practiceFlip);
            if(ThemeConfig.bestArrow())drawBestArrow(c,practiceEvaluation.best(),practiceFlip);
        }
        if(!promotion.isEmpty()){drawPromotionOverlay(c);return;}
        drawMoveList(c,hist,at);
        int y=moveTop()+moveRows()*12+4;
        if(r!=null)line(c,r.category().russian+" · "+accuracyText(ChessAccuracy.moveAccuracy(r))+"%",panelX,y,r.category().color);
        if(practiceEvaluation!=null&&!practiceEvaluation.best().isBlank())line(c,"Лучший: "+ChessEngine.readableMove(board.getFen(),practiceEvaluation.best())+"  "+eval(practiceEvaluation.whiteCp()),panelX,y+13,ACCENT);
        else if(practiceAnalysis!=null)line(c,"Расчёт позиции…",panelX,y+13,MUTED);
    }
    private void drawPromotionOverlay(DrawContext c){
        if(promotion.isEmpty())return;
        List<Move> choices=promotion.stream().sorted(Comparator.comparingInt((Move m)->piecePoints(m.getPromotion())).reversed()).toList();
        int size=Math.max(16,Math.min(cell,38)),gap=2,w=choices.size()*size+(choices.size()-1)*gap;
        int x=bx+(cell*8-w)/2,y=by+(cell*8-size)/2;
        c.fill(x-4,y-4,x+w+4,y+size+4,0xEE202225);
        c.fill(x-4,y-4,x+w+4,y-2,0xFFB5CD9D);
        for(int i=0;i<choices.size();i++){
            int px=x+i*(size+gap);c.fill(px,y,px+size,y+size,0xFF3A3E40);
            PieceArt.draw(c,choices.get(i).getPromotion(),px,y,size,ThemeConfig.appearance().style(),100);
        }
    }
    private boolean choosePromotion(Click click){
        if(promotion.isEmpty())return false;
        List<Move> choices=promotion.stream().sorted(Comparator.comparingInt((Move m)->piecePoints(m.getPromotion())).reversed()).toList();
        int size=Math.max(16,Math.min(cell,38)),gap=2,w=choices.size()*size+(choices.size()-1)*gap;
        int x=bx+(cell*8-w)/2,y=by+(cell*8-size)/2;
        if(click.x()>=x&&click.x()<x+w&&click.y()>=y&&click.y()<y+size){
            int index=Math.min(choices.size()-1,(int)(click.x()-x)/(size+gap));
            Move move=choices.get(index);promotion=List.of();play(move);refresh();
        }
        return true;
    }
    private int moveTop(){
        if(tab==Tab.REVIEW)return by+14;
        return tab==Tab.PLAY&&game.finished()?by+82:by+14;
    }
    private int moveRows(){
        int available=Math.max(1,(controlY()-moveTop()-3)/12);
        return tab==Tab.REVIEW?Math.max(1,Math.min(9,available-7)):tab==Tab.PRACTICE?Math.max(1,available-3):available;
    }
    private int firstMoveRow(int count,int at,int offset){
        int max=Math.max(0,(count+offset+1)/2-moveRows());
        return Math.min(max,Math.max(0,(Math.max(0,at-1)+offset)/2-moveRows()/2));
    }
    private int startBlack(List<LocalGame.Ply> hist){return hist.isEmpty()?0:hist.getFirst().before().split(" ")[1].equals("b")?1:0;}
    private int firstMoveNumber(List<LocalGame.Ply> hist){return hist.isEmpty()?1:Integer.parseInt(hist.getFirst().before().split(" ")[5]);}
    private void drawMoveList(DrawContext c,List<LocalGame.Ply> hist,int at){
        if(!notationSource.equals(hist)){notationSource=List.copyOf(hist);notation=PositionLine.san(hist);}
        int rows=moveRows(),top=moveTop(),offset=startBlack(hist),first=firstMoveRow(hist.size(),at,offset),firstNumber=firstMoveNumber(hist);
        int column=(panelW-28)/2;
        int iconSize=Math.max(8,Math.min(11,cell/5));
        c.fill(panelX,top,panelX+panelW,top+rows*12,0xFF27292B);
        for(int r=0;r<rows;r++){
            int row=first+r,y=top+r*12,white=row*2-offset,black=white+1;
            if(white>=hist.size()&&black>=hist.size())break;
            if(r%2==0)c.fill(panelX,y,panelX+panelW,y+12,0xFF323537);
            c.drawTextWithShadow(textRenderer,(firstNumber+row)+".",panelX+3,y+2,MUTED);
            for(int side=0;side<2;side++){
                int i=side==0?white:black,x=panelX+28+column*side;
                if(i<0||i>=hist.size())continue;
                if(at==i+1)c.fill(x,y,x+column,y+12,0xFF59694E);
                String san=i<notation.length?notation[i]:hist.get(i).move().toString();
                ChessEngine.Review moveReview=tab==Tab.PRACTICE?practiceReviews.get(i):tab==Tab.PLAY&&(review==null||!review.moves().equals(hist))?null:reviews.get(i);
                int reserve=moveReview==null?2:iconSize+3;
                c.drawTextWithShadow(textRenderer,trim(san,column-reserve-3),x+2,y+2,WHITE);
                if(moveReview!=null)MoveBadgeIcon.draw(c,moveReview.category(),x+column-iconSize-2,y+1,iconSize);
            }
        }
        if(hist.isEmpty())c.drawTextWithShadow(textRenderer,"Ходов пока нет",panelX+4,top+3,MUTED);
    }
    private boolean clickMoveList(Click click){
        if((tab!=Tab.PLAY&&tab!=Tab.PRACTICE&&tab!=Tab.REVIEW)||!promotion.isEmpty()||click.x()<panelX+28||click.x()>=panelX+panelW||click.y()<moveTop()||click.y()>=moveTop()+moveRows()*12)return false;
        if(tab==Tab.PRACTICE&&variation==null)return false;
        if(tab==Tab.REVIEW&&(review==null||reviewView==1))return false;
        var hist=tab==Tab.PRACTICE?variation.moves():tab==Tab.REVIEW?review.moves():game.history();
        int at=tab==Tab.PRACTICE?variation.cursor():tab==Tab.REVIEW?(reviewInitial?0:reviewIndex+1):currentViewPly();
        int offset=startBlack(hist),row=firstMoveRow(hist.size(),at,offset)+(int)(click.y()-moveTop())/12;
        int col=click.x()>=panelX+28+(panelW-28)/2?1:0;
        int item=row*2+col-offset;
        if(item>=0&&item<hist.size()){if(tab==Tab.PRACTICE)seekPractice(item+1);else if(tab==Tab.REVIEW)seekReviewPly(item+1);else seekGame(item+1);}
        return true;
    }
    private String clock(Side side) {
        if(game.minutes==0)return "∞";
        long sec=(game.clock(side)+999)/1000; return String.format(Locale.ROOT,"%d:%02d",sec/60,sec%60);
    }
    private void drawProfile(DrawContext c) {
        if(profile==null) {
            if(height>180)c.drawWrappedTextWithShadow(textRenderer,Text.literal("Публичный профиль Chess.com можно загрузить по нику. Вход и пароль не нужны."),16,102,width-32,MUTED);
        }else{
            BlockAvatar.draw(c,profile.username(),16,96,16);
            line(c,"@"+profile.username()+"  "+profile.title(),36,100,WHITE);
            line(c,"Bullet "+rating(profile.bulletRating())+"  Blitz "+rating(profile.blitzRating())+"  Rapid "+rating(profile.rapidRating()),16,114,ACCENT);
            if(!archive.isEmpty()){
                var g=archive.get(archiveIndex);
                line(c,"Chess.com: "+(archiveIndex+1)+"/"+archive.size(),16,135,MUTED);
                line(c,g.white()+" — "+g.black(),16,149,WHITE);
                line(c,g.timeClass(),16,163,MUTED);
            }
        }
        line(c,"Бриллиантовые ходы",16,196,WHITE);
        List<BrilliantMoveArchive.Entry> entries=brilliantEntries;
        if(entries.isEmpty()){line(c,"Появятся после авторазбора завершённых партий.",16,212,MUTED);return;}
        int shown=Math.min(7,Math.max(1,(height-225)/20));
        for(int i=0;i<Math.min(shown,entries.size());i++){
            var e=entries.get(i);int y=212+i*20;
            c.fill(16,y,width-16,y+18,0xFF2B2E31);
            MoveBadgeIcon.draw(c,MoveCategory.BRILLIANT,20,y+3,12);
            String label=e.move()+" · "+e.white()+" — "+e.black();
            c.drawTextWithShadow(textRenderer,trim(label,width-100),38,y+5,WHITE);
            c.drawTextWithShadow(textRenderer,"#"+e.ply(),width-textRenderer.getWidth("#"+e.ply())-25,y+5,MUTED);
        }
        line(c,"Нажми на ход, чтобы открыть партию.",16,height-18,MUTED);
    }
    private static String rating(Integer n){return n==null?"—":n.toString();}
    private String explain(ChessEngine.Review r){return ThemeConfig.russian()?r.explanation():r.explanationEn();}
    private void drawReview(DrawContext c){
        if(review==null){drawHistory(c);return;}
        if(review.moves().isEmpty()){line(c,"В партии нет ходов",16,65,MUTED);return;}
        var ply=review.moves().get(reviewIndex);
        if(reviewBoardIndex!=reviewIndex){reviewBoard.loadFromFen(ply.after());reviewBefore.loadFromFen(ply.before());reviewBoardIndex=reviewIndex;}
        ChessEngine.Review r=reviews.get(reviewIndex);
        if(reviewView==1){drawStatistics(c);return;}
        else{
            drawBoard(c,showBestBefore?reviewBefore:reviewBoard,false,showBestBefore?null:ply.move(),null,Set.of());
            if(showBestBefore&&r!=null)drawBestArrow(c,r.best(),false);
            else{
                if(r!=null&&ThemeConfig.badge())moveBadge(c,ply.move().getTo(),false,r.category());
                if(reviewBoard.isMated())drawEndBadges(c,reviewBoard,false,reviewBoard.getSideToMove()==Side.WHITE?"0-1":"1-0");
                else if(reviewBoard.isDraw()||reviewBoard.isStaleMate())drawEndBadges(c,reviewBoard,false,"1/2-1/2");
            }
        }
        if(r!=null&&ThemeConfig.evalBar()&&reviewView==0)drawEvalBar(c,(ply.before().split(" ")[1].equals("w")?1:-1)*(showBestBefore?r.bestScore():r.score()),false);
        line(c,reviewView==1?"Итоги · "+review.name():showBestBefore?"Лучший вариант":"Разбор · "+review.name(),panelX,by,ACCENT);
        drawMoveList(c,review.moves(),reviewInitial?0:reviewIndex+1);
        int infoY=moveTop()+moveRows()*12+7;
        if(r==null){
            line(c,"Анализ: "+reviews.size()+" / "+review.moves().size(),panelX,infoY,ACCENT);
            line(c,analysisError.isBlank()?"Разбор выполняется автоматически.":"Не удалось завершить анализ.",panelX,infoY+14,MUTED);
        }else{
            MoveBadgeIcon.draw(c,r.category(),panelX,infoY,15);
            line(c,(ThemeConfig.russian()?r.category().russian:r.category().label)+" · "+r.source()+" d"+r.depth(),panelX+21,infoY+3,r.category().color);
            if(infoY+31<controlY()-18)c.drawWrappedTextWithShadow(textRenderer,Text.literal(trim(explain(r),panelW*2)),panelX,infoY+19,panelW,WHITE);
            if(infoY+68<controlY()-18){
                if(!r.played().equalsIgnoreCase(r.best()))line(c,"Лучше было: "+ChessEngine.readableMove(ply.before(),r.best()),panelX,infoY+68,MUTED);
                else line(c,"Ты нашёл лучший ход.",panelX,infoY+68,ACCENT);
            }
        }
        double white=ChessAccuracy.percentage(review.moves(),reviews,Side.WHITE);
        double black=ChessAccuracy.percentage(review.moves(),reviews,Side.BLACK);
        String acc="Точность ChessMC · Б: "+accuracyText(white)+"  Ч: "+accuracyText(black);
        line(c,acc,panelX,controlY()-13,MUTED);
    }
    private void drawStatistics(DrawContext c){
        if(review==null)return;
        int x=16,y0=55,w=width-32;
        int wcol=x+w*2/3,bcol=x+w*5/6;
        int rowH=Math.max(8,Math.min(20,(height-136)/12));
        double white=ChessAccuracy.percentage(review.moves(),reviews,Side.WHITE),black=ChessAccuracy.percentage(review.moves(),reviews,Side.BLACK);
        String result=review.pgn().contains("[Result \"1-0\"]")?"1–0":review.pgn().contains("[Result \"0-1\"]")?"0–1":review.pgn().contains("[Result \"1/2-1/2\"]")?"½–½":"";
        line(c,"Итоги партии "+result+" · "+reviews.size()+"/"+review.moves().size(),x,y0,WHITE);
        c.fill(x,y0+13,x+w,y0+40,0xFF343B40);
        line(c,"Точность (%)",x+6,y0+27,WHITE);
        c.drawCenteredTextWithShadow(textRenderer,"Белые",wcol,y0+15,WHITE);
        c.drawCenteredTextWithShadow(textRenderer,"Чёрные",bcol,y0+15,MUTED);
        c.drawCenteredTextWithShadow(textRenderer,accuracyText(white),wcol,y0+27,WHITE);
        c.drawCenteredTextWithShadow(textRenderer,accuracyText(black),bcol,y0+27,MUTED);
        var wc=new EnumMap<MoveCategory,Integer>(MoveCategory.class);
        var bc=new EnumMap<MoveCategory,Integer>(MoveCategory.class);
        for(var e:reviews.entrySet()){
            if(e.getKey()>=review.moves().size())continue;
            var counts=review.moves().get(e.getKey()).before().split(" ")[1].equals("w")?wc:bc;
            counts.merge(e.getValue().category(),1,Integer::sum);
        }
        int y=y0+42;
        for(MoveCategory cat:MoveCategory.values()){
            if(cat.ordinal()%2==0)c.fill(x,y,x+w,y+rowH,0xFF2D3439);
            MoveBadgeIcon.draw(c,cat,x+5,y+1,Math.min(14,rowH-2));
            line(c,trim(cat.russian,wcol-x-40),x+24,y+Math.max(0,(rowH-8)/2),cat.color);
            c.drawCenteredTextWithShadow(textRenderer,Integer.toString(wc.getOrDefault(cat,0)),wcol,y+Math.max(0,(rowH-8)/2),WHITE);
            c.drawCenteredTextWithShadow(textRenderer,Integer.toString(bc.getOrDefault(cat,0)),bcol,y+Math.max(0,(rowH-8)/2),MUTED);
            y+=rowH;
        }
    }
    private void drawBestArrow(DrawContext c,String uci,boolean flip){
        if(uci==null||!uci.matches("[a-h][1-8][a-h][1-8][qrbn]?"))return;
        try{drawArrow(c,new Arrow(Square.valueOf(uci.substring(0,2).toUpperCase(Locale.ROOT)),Square.valueOf(uci.substring(2,4).toUpperCase(Locale.ROOT))),flip,0xFF76D0C3);}
        catch(IllegalArgumentException ignored){}
    }
    private void drawEvalBar(DrawContext c,int whiteCp,boolean flip){
        int total=cell*8;double probability=MoveClassifier.expected(whiteCp);
        int filled=(int)Math.round(total*(flip?1-probability:probability));
        int top=flip?0xFFF3E7D3:0xFF182531,bottom=flip?0xFF182531:0xFFF3E7D3;
        int left=bx-21,right=bx-12;
        c.fill(left-1,by-1,right+1,by+total+1,0xFF63717A);
        c.fill(left,by,right,by+total,top);c.fill(left,by+total-filled,right,by+total,bottom);
    }
    /** Original geometric king-result badges (only on the terminal position). */
    private void drawEndBadges(DrawContext c,Board board,boolean flip,String result){
        if(result.equals("*"))return;
        for(Side side:Side.values()){
            Square king=board.getKingSquare(side);if(king==null||king==Square.NONE)continue;
            boolean draw=result.equals("1/2-1/2"),win=result.equals("1-0")&&side==Side.WHITE||result.equals("0-1")&&side==Side.BLACK;
            int n=Math.max(12,Math.min(23,cell/2)),x=sx(king,flip)+cell/2-n,y=sy(king,flip)-cell/2;
            int bg=draw?0xFF718394:win?0xFF548A52:0xFFAE454B;
            c.fill(x+2,y,x+n-2,y+n,bg);c.fill(x,y+2,x+n,y+n-2,bg);
            if(draw){c.fill(x+n/4,y+n/3,x+n*3/4,y+n/3+2,WHITE);c.fill(x+n/4,y+n*2/3,x+n*3/4,y+n*2/3+2,WHITE);}
            else if(win){
                c.fill(x+n/4,y+n/2,x+n*3/4,y+n*3/4,WHITE);
                c.fill(x+n/4,y+n/3,x+n/4+2,y+n/2,WHITE);
                c.fill(x+n/2-1,y+n/4,x+n/2+2,y+n/2,WHITE);
                c.fill(x+n*3/4-2,y+n/3,x+n*3/4,y+n/2,WHITE);
            }else{
                for(int i=n/4;i<n*3/4;i++){c.fill(x+i,y+i,x+i+2,y+i+2,WHITE);c.fill(x+n-1-i,y+i,x+n+1-i,y+i+2,WHITE);}
            }
        }
    }
    private void moveBadge(DrawContext c,Square s,boolean flip,MoveCategory cat){
        int f=s.ordinal()%8,r=s.ordinal()/8;
        int x=bx+(flip?7-f:f)*cell,y=by+(flip?r:7-r)*cell;
        int size=Math.max(10,Math.min(18,cell/3));
        MoveBadgeIcon.draw(c,cat,x+cell-size,y+1,size);
    }
    private String eval(int cp){if(Math.abs(cp)>99000)return cp>0?"мат +":"мат −";return String.format(Locale.ROOT,"%+.2f",cp/100.0);}
    private Set<Square> selectedLegal(Board b,Square from){
        String key=b.getFen()+"|"+from;
        if(!key.equals(legalCacheKey)){
            var out=new HashSet<Square>();for(Move m:b.legalMoves())if(m.getFrom()==from)out.add(m.getTo());
            legalCache=Set.copyOf(out);legalCacheKey=key;
        }
        return legalCache;
    }
    private void drawBoard(DrawContext c,Board board,boolean flip,Move last,Square selection,Set<Square> legal){
        drawBoard(c,board,flip,last,selection,legal,ThemeConfig.appearance());
    }
    private void drawBoard(DrawContext c,Board board,boolean flip,Move last,Square selection,Set<Square> legal,BoardAppearance theme){
        Square checked=board.isKingAttacked()?board.getKingSquare(board.getSideToMove()):null;
        for(int r=0;r<8;r++)for(int f=0;f<8;f++){
            int x=bx+f*cell,y=by+r*cell;Square s=square(f,r,flip);
            c.fill(x,y,x+cell,y+cell,(r+f)%2==0?theme.light():theme.dark());
            if(last!=null&&(s==last.getFrom()||s==last.getTo()))c.fill(x,y,x+cell,y+cell,BoardAppearance.alpha(theme.highlight(),110));
            if(tab==Tab.PLAY&&viewPly<0&&(s==premoveFrom||s==premoveTo))c.fill(x,y,x+cell,y+cell,0x99E26464);
            if(s==selection)c.fill(x,y,x+cell,y+cell,BoardAppearance.alpha(theme.highlight(),175));
            if(checked==s)c.fill(x,y,x+cell,y+cell,0x99EF5959);
            if(!(draggingPiece&&dragFrom==s))PieceArt.draw(c,board.getPiece(s),x,y,cell,theme.style(),theme.scale());
            if(theme.legalDots()&&legal.contains(s)){
                int d=Math.max(2,cell/7), cx=x+cell/2,cy=y+cell/2;
                c.fill(cx-d,cy-d,cx+d,cy+d,BoardAppearance.alpha(theme.highlight(),205));
            }
        }
        if(tab==Tab.PLAY||tab==Tab.REVIEW||tab==Tab.PRACTICE){
            for(Arrow a:arrows)drawArrow(c,a,flip);
            if(rightStart!=null&&arrowEnd!=null&&rightStart!=arrowEnd)drawArrow(c,new Arrow(rightStart,arrowEnd),flip,ThemeConfig.appearance().arrow());
        }
        if(draggingPiece&&dragFrom!=null){
            Piece carried=board.getPiece(dragFrom);
            PieceArt.draw(c,carried,dragMouseX-cell/2,dragMouseY-cell/2,cell,theme.style(),theme.scale());
        }
        if(theme.coordinates())for(int i=0;i<8;i++){
            c.drawCenteredTextWithShadow(textRenderer,String.valueOf((char)((flip?'h':'a')+(flip?-i:i))),bx+i*cell+cell/2,by+cell*8+2,MUTED);
            c.drawCenteredTextWithShadow(textRenderer,String.valueOf(flip?i+1:8-i),bx-7,by+i*cell+cell/2-4,MUTED);
        }
    }
    private int sx(Square s,boolean flip){int f=s.ordinal()%8;return bx+(flip?7-f:f)*cell+cell/2;}
    private int sy(Square s,boolean flip){int r=s.ordinal()/8;return by+(flip?r:7-r)*cell+cell/2;}
    private void drawArrow(DrawContext c,Arrow a,boolean flip){drawArrow(c,a,flip,ThemeConfig.appearance().arrow());}
    private void drawArrow(DrawContext c,Arrow a,boolean flip,int rgb){
        int x=sx(a.from,flip),y=sy(a.from,flip),xx=sx(a.to,flip),yy=sy(a.to,flip);
        int d=Math.max(2,cell/12),color=BoardAppearance.alpha(rgb,205);
        if(a.from==a.to){c.drawStrokedRectangle(x-cell/2+2,y-cell/2+2,cell-4,cell-4,color);return;}
        double dx=xx-x,dy=yy-y,len=Math.hypot(dx,dy),ux=dx/len,uy=dy/len;
        for(int i=0;i<(int)len;i+=Math.max(1,d/2)){int px=(int)(x+ux*i),py=(int)(y+uy*i);c.fill(px-d,py-d,px+d,py+d,color);}
        for(int j=0;j<cell/3;j++){
            int px=(int)(xx-ux*j),py=(int)(yy-uy*j),spread=j/2;
            for(int k=-spread;k<=spread;k++){int ax=(int)(px-uy*k),ay=(int)(py+ux*k);c.fill(ax-d,ay-d,ax+d,ay+d,color);}
        }
    }
    private Square target(Click click,boolean flip){
        if(click.x()<bx||click.x()>=bx+cell*8||click.y()<by||click.y()>=by+cell*8)return null;
        return square((int)((click.x()-bx)/cell),(int)((click.y()-by)/cell),flip);
    }
    private void tryPremove(){
        if(viewPly>=0||tab!=Tab.PLAY||premoveFrom==null||premoveTo==null||!game.humanTurn()||game.mode==LocalGame.Mode.FRIEND||game.mode==LocalGame.Mode.ONLINE&&ONLINE.busy())return;
        Square from=premoveFrom,to=premoveTo;premoveFrom=premoveTo=null;
        game.board.legalMoves().stream().filter(m->m.getFrom()==from&&m.getTo()==to)
                .sorted(Comparator.comparing(m->!m.getPromotion().name().endsWith("QUEEN"))).findFirst().ifPresent(this::play);
    }
    private void line(DrawContext c,String s,int x,int y,int color){
        c.drawTextWithShadow(textRenderer,trim(s,width-x-13),x,y,color);
    }
    private String trim(String s,int max){return textRenderer.trimToWidth(s,Math.max(0,max));}
    private static Square square(int col,int row,boolean flip) {
        int file=flip?7-col:col, rank=flip?row:7-row;
        return Square.valueOf(""+(char)('A'+file)+(rank+1));
    }
    private boolean clickProfileBrilliant(Click click){
        if(tab!=Tab.PROFILE||click.button()!=0||click.y()<212)return false;
        List<BrilliantMoveArchive.Entry> entries=brilliantEntries;
        int row=(int)(click.y()-212)/20;if(row<0||row>=Math.min(7,Math.max(1,(height-225)/20))||row>=entries.size())return false;
        var entry=entries.get(row);java.nio.file.Path file=GameArchive.findByFileName(entry.gameFile());
        if(file==null){message="Исходная партия больше не найдена в истории.";return true;}
        try{
            loadReview(GameArchive.open(file));reviewIndex=Math.max(0,Math.min(review.moves().size()-1,entry.ply()-1));
            switchTo(Tab.REVIEW);if(review!=null&&!review.moves().isEmpty())runReview(true);
        }catch(Exception e){message="Не удалось открыть партию.";}
        return true;
    }
    @Override public boolean mouseClicked(Click click,boolean doubled){
        if(!promotion.isEmpty()&&click.button()==0)return choosePromotion(click);
        if(click.button()==0){arrows.clear();rightStart=null;arrowEnd=null;}
        if(click.button()==0&&click.y()>=23&&click.y()<45){
            int gap=4,navW=Math.max(1,(width-20-gap*4)/5),dx=(int)click.x()-10;
            if(dx>=0&&dx<5*(navW+gap)){
                int index=dx/(navW+gap);
                if(index<5&&dx%(navW+gap)<navW){
                    Tab[] tabs={Tab.HOME,Tab.PLAY,Tab.ONLINE,Tab.REVIEW,Tab.PROFILE};
                    switchTo(tabs[index]);return true;
                }
            }
        }
        if(click.button()==0&&clickMoveList(click))return true;
        if(click.button()==0&&clickHistoryList(click))return true;
        if(click.button()==0&&clickProfileBrilliant(click))return true;
        Square target=target(click,tab==Tab.PLAY&&flipped||tab==Tab.PRACTICE&&practiceFlip);
        if((tab==Tab.PLAY||tab==Tab.REVIEW||tab==Tab.PRACTICE)&&click.button()==1&&target!=null){rightStart=target;return true;}
        if(tab==Tab.PRACTICE&&variation!=null&&click.button()==0&&target!=null&&promotion.isEmpty()){
            if(!practiceHumanTurn())return true;
            var legal=variation.board().legalMoves();
            if(selected!=null){
                var choices=legal.stream().filter(m->m.getFrom()==selected&&m.getTo()==target).toList();
                if(choices.size()>1){promotion=choices;refresh();return true;}
                if(choices.size()==1){play(choices.getFirst());return true;}
            }
            selected=legal.stream().anyMatch(m->m.getFrom()==target)?target:null;
            dragFrom=selected;dragMouseX=(int)click.x();dragMouseY=(int)click.y();draggingPiece=false;
            return true;
        }
        if(tab==Tab.PLAY&&click.button()==0&&target!=null&&promotion.isEmpty()){
            arrows.clear();
            if(game.finished()||viewPly>=0)return true;
            if(!game.humanTurn()&&game.mode!=LocalGame.Mode.FRIEND){
                if(selected==null){
                    Piece piece=game.board.getPiece(target);
                    selected=piece!=Piece.NONE&&piece.name().startsWith(game.human.name())?target:null;
                    dragFrom=selected;dragMouseX=(int)click.x();dragMouseY=(int)click.y();draggingPiece=false;
                }else{premoveFrom=selected;premoveTo=target;selected=null;dragFrom=null;draggingPiece=false;}
                return true;
            }
            
            var legal=game.board.legalMoves();
            if(selected!=null){
                List<Move> choices=legal.stream().filter(m->m.getFrom()==selected&&m.getTo()==target).toList();
                if(choices.size()>1){promotion=choices;refresh();return true;}
                if(choices.size()==1){play(choices.getFirst());return true;}
            }
            selected=legal.stream().anyMatch(m->m.getFrom()==target)?target:null;
            dragFrom=selected;dragMouseX=(int)click.x();dragMouseY=(int)click.y();draggingPiece=false;
            return true;
        }
        return super.mouseClicked(click,doubled);
    }
    @Override public boolean mouseDragged(Click click,double deltaX,double deltaY){
        if(click.button()==1&&rightStart!=null){
            arrowEnd=target(click,tab==Tab.PLAY&&flipped||tab==Tab.PRACTICE&&practiceFlip);
            return true;
        }
        if(click.button()==0&&dragFrom!=null){
            draggingPiece=true;dragMouseX=(int)click.x();dragMouseY=(int)click.y();return true;
        }
        return super.mouseDragged(click,deltaX,deltaY);
    }
    @Override public boolean mouseReleased(Click click){
        boolean flip=tab==Tab.PLAY&&flipped||tab==Tab.PRACTICE&&practiceFlip;
        if(click.button()==1&&rightStart!=null){
            Square end=target(click,flip);
            if(end!=null){Arrow a=new Arrow(rightStart,end);if(!arrows.remove(a)&&arrows.size()<32)arrows.add(a);}
            rightStart=null;arrowEnd=null;return true;
        }
        if(click.button()==0&&dragFrom!=null){
            Square from=dragFrom,to=target(click,flip);dragFrom=null;draggingPiece=false;
            if(to==null||to==from)return true;
            if(tab==Tab.PRACTICE&&variation!=null){
                if(!practiceHumanTurn())return true;
                List<Move> choices=variation.board().legalMoves().stream().filter(m->m.getFrom()==from&&m.getTo()==to).toList();
                if(choices.size()>1){promotion=choices;refresh();return true;}
                if(choices.size()==1){play(choices.getFirst());return true;}
            }
            if(tab==Tab.PLAY&&!game.finished()&&viewPly<0){
                if(!game.humanTurn()&&game.mode!=LocalGame.Mode.FRIEND){premoveFrom=from;premoveTo=to;selected=null;return true;}
                List<Move> choices=game.board.legalMoves().stream().filter(m->m.getFrom()==from&&m.getTo()==to).toList();
                if(choices.size()>1){promotion=choices;refresh();return true;}
                if(choices.size()==1){play(choices.getFirst());return true;}
            }
            return true;
        }
        return super.mouseReleased(click);
    }
    private void play(Move move){
        if(tab==Tab.PRACTICE&&variation!=null){if(practiceHumanTurn())playPractice(move);return;}
        if(viewPly>=0)return;
        if(game.mode==LocalGame.Mode.ONLINE)ONLINE.move(move.toString(),game.history().size());
        else game.play(move);
        selected=null;refresh();
    }
    private static String safeError(Throwable e){
        if(e instanceof ExecutionException&&e.getCause()!=null)e=e.getCause();
        String s=e.getMessage();return s==null?e.getClass().getSimpleName():s;
    }
    public static void onDuelAccepted(Wire.State acceptedState) {
        if(acceptedState==null)return;
        MinecraftClient mc=MinecraftClient.getInstance();
        ONLINE.adopt(ThemeConfig.relayAddress(),acceptedState);
        ChessMCClient.PRESENCE.disconnect();
        LocalGame game=ChessMCClient.GAME;
        if(game.finished())GameArchive.store(game);
        game.start(LocalGame.Mode.ONLINE,ChessEngine.Level.MEDIUM,Side.valueOf(acceptedState.color()),acceptedState.minutes());
        game.syncOnline(acceptedState);
        Screen previous=mc.currentScreen;
        if(previous instanceof ChessHubScreen hub)previous=hub.parent;
        mc.setScreen(new ChessHubScreen(previous,game));
    }
    @Override public void close(){game.stopClock();cancelBot();cancelLive();cancelPractice();cancelAnalysis();if(profileTask!=null)profileTask.cancel(true);MinecraftClient.getInstance().setScreen(parent);}
    @Override public void removed(){game.stopClock();cancelBot();cancelLive();cancelPractice();cancelAnalysis();if(profileTask!=null)profileTask.cancel(true);}
}
