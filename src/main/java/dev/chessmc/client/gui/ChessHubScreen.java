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

    private final Screen parent;
    private final LocalGame game;
    private Tab tab=Tab.HOME;
    private int bx,by,cell,panelX,panelW;
    private static final OnlineClient ONLINE=new OnlineClient();
    private static final String[] BOTS={"ChessMC", "ItzRealMe", "Swight", "coldified", "Flowtives", "sweatgod", "Marlowww"};
    private int botIndex=0;
    private Square selected, premoveFrom, premoveTo, rightStart;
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
    private boolean practiceFlip=false;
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
        game.stopClock(); selected=null; promotion=List.of();arrows.clear();rightStart=null;
        if(t!=Tab.PLAY){premoveFrom=premoveTo=null;cancelLive();}
        if(t!=Tab.APPEARANCE)customColors=false;
        tab=t; message=""; refresh();
    }
    private void layoutBoard() {
        int right=Math.max(132,Math.min(300,width*35/100));
        boolean gameView=tab==Tab.PLAY||tab==Tab.PRACTICE;
        cell=Math.max(8,Math.min(100,Math.min((width-right-36)/8,(height-(gameView?110:84))/8)));
        bx=Math.max(14,(width-(cell*8+right+14))/2); by=gameView?62:60;
        panelX=bx+cell*8+14; panelW=Math.max(90,width-panelX-12);
    }
    private void homeButtons() {
        int w=Math.min(252,width-28),x=(width-w)/2,y=Math.max(56,(height-158)/2),half=(w-4)/2;
        button("Играть онлайн",x,y,w,()->switchTo(Tab.ONLINE));
        button("Вдвоём на одном ПК",x,y+23,w,()->openSetup(LocalGame.Mode.FRIEND));
        button("Играть с ботом",x,y+46,w,()->openSetup(LocalGame.Mode.BOT));
        button("Разбор и партии",x,y+69,w,()->switchTo(Tab.REVIEW));
        button("Оформление",x,y+92,half,()->switchTo(Tab.APPEARANCE));
        button("Движок",x+half+4,y+92,half,()->switchTo(Tab.ENGINE));
        button("Профиль",x,y+115,w,()->switchTo(Tab.PROFILE));
        if(height>=245)button("Текущая партия",x,y+138,w,()->switchTo(Tab.PLAY));
    }
    private void openSetup(LocalGame.Mode mode){
        nextMode=mode;switchTo(Tab.SETUP);
    }
    private void newLocalGame(LocalGame.Mode mode,ChessEngine.Level level,Side side,int minutes,String name){
        if(ONLINE.state()!=null||ONLINE.busy()){message="Сначала выйди из сетевой партии.";return;}
        if(game.finished())GameArchive.store(game);
        cancelBot();cancelLive();cancelAnalysis();arrows.clear();premoveFrom=premoveTo=null;
        game.start(mode,level,side,minutes);game.botName=name;
        viewPly=-1;flipped=mode==LocalGame.Mode.BOT&&side==Side.BLACK;live=false;switchTo(Tab.PLAY);
    }
    private int controlY(){return Math.max(by+50,height-(tab==Tab.PLAY&&game.finished()?110:88));}
    private int currentViewPly(){
        int n=game.history().size();return viewPly<0?n:Math.min(viewPly,n);
    }
    private void seekGame(int ply){
        int n=game.history().size();viewPly=ply>=n?-1:Math.max(0,ply);
        selected=null;promotion=List.of();premoveFrom=premoveTo=null;arrows.clear();rightStart=null;refresh();
    }
    private void seekPractice(int ply){
        if(variation==null)return;
        variation.seek(ply);selected=null;promotion=List.of();arrows.clear();rightStart=null;refresh();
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
    private void startVariation(String fen,Tab back,boolean flip){
        if(onlineInProgress()){message="Варианты доступны после сетевой партии.";return;}
        if(back==Tab.PLAY&&!game.finished()){message="Заверши партию перед продолжением позиции.";return;}
        variation=new PositionLine(fen);variationReturn=back;practiceFlip=flip;
        cancelAnalysis();switchTo(Tab.PRACTICE);
    }
    private void continueGamePosition(){
        var history=game.history();
        startVariation(PositionLine.fenAt(history,game.board.getFen(),currentViewPly()),Tab.PLAY,flipped);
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
    private void promotionButtons(){
        int y=by+12;
        for(int i=0;i<promotion.size();i++){
            Move m=promotion.get(i);
            button(promotionName(m),panelX,y+i*22,panelW,()->{promotion=List.of();play(m);refresh();});
        }
    }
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
            if(!game.history().isEmpty())button("Разбор",panelX+half+4,y+44,half,()->openReview(ReviewGame.local(game)));
            button("Продолжить самому",panelX,y+66,w,this::continueGamePosition);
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
        button("Начало",panelX+half+4,y+22,half,()->seekPractice(0));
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
            nextMode=nextMode==LocalGame.Mode.BOT?LocalGame.Mode.FRIEND:LocalGame.Mode.BOT;refresh();});
        if(nextMode==LocalGame.Mode.BOT)button("Бот: "+BOTS[botIndex]+" • "+nextLevel.label,x,y+24,w,()->{
            botIndex=(botIndex+1)%BOTS.length;
            nextLevel=botIndex<=1?ChessEngine.Level.EASY:botIndex<=4?ChessEngine.Level.MEDIUM:ChessEngine.Level.HARD;refresh();});
        if(nextMode==LocalGame.Mode.BOT)button("Цвет: "+(nextSide==Side.WHITE?"белые":"чёрные"),x,y+48,w,()->{
            nextSide=nextSide==Side.WHITE?Side.BLACK:Side.WHITE;refresh();});
        button("Часы: "+(nextMinutes==0?"без времени":nextMinutes+" мин"),x,nextMode==LocalGame.Mode.BOT?y+72:y+24,w,()->{
            nextMinutes=switch(nextMinutes){case 0->1;case 1->3;case 3->5;case 5->10;case 10->15;default->0;};refresh();});
        button("Оформление доски",x,nextMode==LocalGame.Mode.BOT?y+96:y+48,w,()->switchTo(Tab.APPEARANCE));
        button("Начать партию",x,nextMode==LocalGame.Mode.BOT?y+124:y+76,w,()->newLocalGame(nextMode,nextLevel,nextSide,nextMinutes,BOTS[botIndex]));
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
    private void invalidateReviews(){cancelLive();cancelAnalysis();reviews.clear();analysisError="";}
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
                cancelBot();cancelLive();cancelAnalysis();arrows.clear();premoveFrom=premoveTo=null;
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
        if(n>=0&&n!=liveIndex&&liveTask==null){liveIndex=n;var p=hist.get(n);liveTask=WORK.submit(()->ChessEngine.review(p.before(),p.move()));}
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
            button("Вставить PGN",16,84,width-32,this::importPgn);
            if(game.finished()&&!game.history().isEmpty())button("Моя партия",16,110,width-32,()->openReview(ReviewGame.local(game)));
            saved=GameArchive.list();
            if(!saved.isEmpty()){
                historyIndex=Math.min(historyIndex,saved.size()-1);
                button("<",16,140,32,()->{historyIndex=Math.floorMod(historyIndex-1,saved.size());refresh();});
                button(">",52,140,32,()->{historyIndex=(historyIndex+1)%saved.size();refresh();});
                button("История "+(historyIndex+1)+"/"+saved.size(),88,140,width-104,()->{
                    try{openReview(GameArchive.open(saved.get(historyIndex)));}catch(Exception e){message="Не удалось открыть PGN";}
                });
            }
            return;
        }
        int half=(panelW-4)/2, y=by+60;
        button("<",panelX,y,half,()->navigateReview(-1));
        button(">",panelX+half+4,y,half,()->navigateReview(1));
        button("Этот ход",panelX,y+22,half,()->runReview(false));
        button(analysis!=null&&!analysis.isDone()?"Стоп":"Весь разбор",panelX+half+4,y+22,half,()->{
            if(analysis!=null&&!analysis.isDone()) {cancelAnalysis();refresh();} else runReview(true);
        });
        button(switch(reviewView){case 0->"Почему?";case 1->"Статистика";case 2->ThemeConfig.bestArrow()?"Лучший":"Доска";default->"Доска";},panelX,y+44,half,()->{reviewView=(reviewView+1)%(ThemeConfig.bestArrow()?4:3);refresh();});
        button("Вариант",panelX+half+4,y+44,half,()->{
            var ply=review.moves().get(reviewIndex);
            startVariation(reviewView==3?ply.before():ply.after(),Tab.REVIEW,false);
        });
        button("История",panelX,y+66,half,()->{cancelAnalysis();review=null;reviewView=0;refresh();});
        button("PGN",panelX+half+4,y+66,half,()->{client.keyboard.setClipboard(review.pgn());message="PGN скопирован";});
    }
    private void importPgn() {
        try {openReview(ReviewGame.parse(client.keyboard.getClipboard(),"Импорт PGN"));message="PGN загружен; автоматический анализ запущен";}
        catch(RuntimeException e){message="Не удалось прочитать PGN: "+safeError(e);}
    }
    private void loadReview(ReviewGame data) {
        cancelAnalysis(); reviews.clear(); review=data; reviewView=0; reviewIndex=0; reviewBoardIndex=-1; analysisError="";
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
        if(review==null||analysis!=null&&!analysis.isDone())return;
        if((game.mode==LocalGame.Mode.ONLINE&&!game.finished())||ONLINE.state()!=null&&ONLINE.state().phase().equals("waiting")){message="Разбор доступен после сетевой партии.";return;}
        var plies=review.moves(); int from=all?0:reviewIndex, to=all?plies.size():reviewIndex+1;
        int generation=++analysisGeneration; analysisError="";
        analysis=WORK.submit(()->{
            try {
                for(int i=from;i<to;i++){
                    if(Thread.currentThread().isInterrupted()||generation!=analysisGeneration)return;
                    if(reviews.containsKey(i))continue;
                    var ply=plies.get(i);var r=ChessEngine.review(ply.before(),ply.move());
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
    @Override public void render(DrawContext c,int mx,int my,float delta) {
        pollProfile();pollOnline();
        if(tab==Tab.ONLINE) {
            String nextPresenceSignature=presenceSignature();
            if(!nextPresenceSignature.equals(presenceUiSignature)) {
                presenceUiSignature=nextPresenceSignature;
                refresh();
            }
        }
        if(analysis!=null&&analysis.isDone()){analysis=null;if(tab==Tab.REVIEW)refresh();}
        if(tab==Tab.PLAY){if(game.mode!=LocalGame.Mode.ONLINE)tickGame();tickLive();}
        if(game.finished())GameArchive.store(game);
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
        int size=13,bw=cell*8,tw=textRenderer.getWidth(time)+7;
        BlockAvatar.draw(c,name,bx,y,size);
        c.drawTextWithShadow(textRenderer,trim(name,bw-size-tw-8),bx+size+4,y+3,WHITE);
        c.fill(bx+bw-tw,y,bx+bw,y+14,game.board.getSideToMove()==side&&!game.finished()?0xFF515653:0xFF303335);
        c.drawTextWithShadow(textRenderer,time,bx+bw-textRenderer.getWidth(time)-3,y+3,WHITE);
    }
    private void drawPlay(DrawContext c) {
        var hist=game.history();int at=currentViewPly();
        Move last=at==0?null:hist.get(at-1).move();
        Board board=viewedGameBoard();
        Set<Square> legal=new HashSet<>();
        if(viewPly<0&&selected!=null&&game.humanTurn())for(Move m:board.legalMoves())if(m.getFrom()==selected)legal.add(m.getTo());
        drawBoard(c,board,flipped,last,viewPly<0?selected:null,legal);
        drawPlayer(c,flipped?Side.WHITE:Side.BLACK,by-16);
        drawPlayer(c,flipped?Side.BLACK:Side.WHITE,by+cell*8+13);
        String status=game.finished()?game.reason()+" "+game.result():game.botTurn()?"Ход бота":game.board.isKingAttacked()?"Шах":"Ход "+(game.board.getSideToMove()==Side.WHITE?"белых":"чёрных");
        var st=ONLINE.state();
        if(game.finished()&&st!=null&&"received".equals(st.rematch()))status="Предложен реванш";
        else if(game.finished()&&st!=null&&"sent".equals(st.rematch()))status="Ждём реванш";
        else if(viewPly>=0&&at<hist.size())status="Просмотр • "+at+"/"+hist.size();
        else if(!game.finished()&&live&&viewPly<0&&game.mode==LocalGame.Mode.BOT&&liveResult!=null)status=liveResult.category().badge+" "+liveResult.label();
        c.drawTextWithShadow(textRenderer,trim(status,panelW),panelX,by,ACCENT);
        if(!promotion.isEmpty())return;
        drawMoveList(c,hist,at);
        if(live&&viewPly<0&&game.mode==LocalGame.Mode.BOT&&liveResult!=null){
            var r=liveResult;
            if(ThemeConfig.badge()&&liveCompletedIndex>=0&&liveCompletedIndex<hist.size()&&hist.size()-liveCompletedIndex<=2)
                moveBadge(c,hist.get(liveCompletedIndex).move().getTo(),flipped,r.category());
            if(ThemeConfig.evalBar())drawEvalBar(c,game.human==Side.WHITE?r.score():-r.score(),flipped);
        }
    }
    private void drawPractice(DrawContext c){
        if(variation==null)return;
        var hist=variation.moves();int at=variation.cursor();Board board=variation.board();
        Set<Square> legal=new HashSet<>();
        if(selected!=null)for(Move m:board.legalMoves())if(m.getFrom()==selected)legal.add(m.getTo());
        drawBoard(c,board,practiceFlip,at==0?null:hist.get(at-1).move(),selected,legal);
        line(c,"Вариант · без часов",bx,by-14,MUTED);
        c.drawTextWithShadow(textRenderer,trim(board.isMated()?"Мат":board.isStaleMate()?"Пат":board.getSideToMove()==Side.WHITE?"Ход белых":"Ход чёрных",panelW),panelX,by,ACCENT);
        if(promotion.isEmpty())drawMoveList(c,hist,at);
    }
    private int moveTop(){return by+14;}
    private int moveRows(){return Math.max(1,(controlY()-moveTop()-3)/12);}
    private int firstMoveRow(int count,int at,int offset){
        int max=Math.max(0,(count+offset+1)/2-moveRows());
        return Math.min(max,Math.max(0,(Math.max(0,at-1)+offset)/2-moveRows()/2));
    }
    private int startBlack(List<LocalGame.Ply> hist){return hist.isEmpty()?0:hist.getFirst().before().split(" ")[1].equals("b")?1:0;}
    private int firstMoveNumber(List<LocalGame.Ply> hist){return hist.isEmpty()?1:Integer.parseInt(hist.getFirst().before().split(" ")[5]);}
    private void drawMoveList(DrawContext c,List<LocalGame.Ply> hist,int at){
        if(!notationSource.equals(hist)){notationSource=List.copyOf(hist);notation=PositionLine.san(hist);}
        int rows=moveRows(),top=moveTop(),offset=startBlack(hist),first=firstMoveRow(hist.size(),at,offset);
        int column=(panelW-28)/2;
        c.fill(panelX,top,panelX+panelW,top+rows*12,0xFF27292B);
        for(int r=0;r<rows;r++){
            int row=first+r,y=top+r*12,white=row*2-offset,black=white+1;
            if(white>=hist.size()&&black>=hist.size())break;
            if(r%2==0)c.fill(panelX,y,panelX+panelW,y+12,0xFF323537);
            c.drawTextWithShadow(textRenderer,(firstMoveNumber(hist)+row)+".",panelX+3,y+2,MUTED);
            for(int side=0;side<2;side++){
                int i=side==0?white:black,x=panelX+28+column*side;
                if(i<0||i>=hist.size())continue;
                if(at==i+1)c.fill(x,y,x+column,y+12,0xFF59694E);
                String san=i<notation.length?notation[i]:hist.get(i).move().toString();
                c.drawTextWithShadow(textRenderer,trim(san,column-3),x+2,y+2,WHITE);
            }
        }
        if(hist.isEmpty())c.drawTextWithShadow(textRenderer,"Ходов пока нет",panelX+4,top+3,MUTED);
    }
    private boolean clickMoveList(Click click){
        if((tab!=Tab.PLAY&&tab!=Tab.PRACTICE)||!promotion.isEmpty()||click.x()<panelX+28||click.x()>=panelX+panelW||click.y()<moveTop()||click.y()>=moveTop()+moveRows()*12)return false;
        if(tab==Tab.PRACTICE&&variation==null)return false;
        var hist=tab==Tab.PRACTICE?variation.moves():game.history();
        int at=tab==Tab.PRACTICE?variation.cursor():currentViewPly();
        int offset=startBlack(hist),row=firstMoveRow(hist.size(),at,offset)+(int)(click.y()-moveTop())/12;
        int col=click.x()>=panelX+28+(panelW-28)/2?1:0;
        int item=row*2+col-offset;
        if(item>=0&&item<hist.size()){if(tab==Tab.PRACTICE)seekPractice(item+1);else seekGame(item+1);}
        return true;
    }
    private String clock(Side side) {
        if(game.minutes==0)return "∞";
        long sec=(game.clock(side)+999)/1000; return String.format(Locale.ROOT,"%d:%02d",sec/60,sec%60);
    }
    private void drawProfile(DrawContext c) {
        if(profile==null) {
            if(height>180) c.drawWrappedTextWithShadow(textRenderer,Text.literal("Введи публичный ник Chess.com. Вход, пароль и токены не нужны. Доступны только открытые данные."),16,102,width-32,MUTED);
            return;
        }
        BlockAvatar.draw(c,profile.username(),16,96,16);
        line(c,"@"+profile.username()+"  "+profile.title(),36,100,WHITE);
        line(c,"Bullet "+rating(profile.bulletRating())+"  Blitz "+rating(profile.blitzRating())+"  Rapid "+rating(profile.rapidRating()),16,114,ACCENT);
        if(!archive.isEmpty()){
            var g=archive.get(archiveIndex);
            line(c,"Последние партии: "+(archiveIndex+1)+"/"+archive.size(),16,135,MUTED);
            line(c,g.white()+" — "+g.black(),16,149,WHITE);
            line(c,g.timeClass(),16,163,MUTED);
        } else line(c,"Нет загруженных партий",16,138,MUTED);
    }
    private static String rating(Integer n){return n==null?"—":n.toString();}
    private String explain(ChessEngine.Review r){return ThemeConfig.russian()?r.explanation():r.explanationEn();}
    private void drawReview(DrawContext c){
        if(review==null){
            line(c,"Разбор завершённых партий и PGN",16,65,WHITE);return;
        }
        if(review.moves().isEmpty()){line(c,"В партии нет ходов",16,65,MUTED);return;}
        var ply=review.moves().get(reviewIndex);
        if(reviewBoardIndex!=reviewIndex){reviewBoard.loadFromFen(ply.after());reviewBefore.loadFromFen(ply.before());reviewBoardIndex=reviewIndex;}
        ChessEngine.Review r=reviews.get(reviewIndex);
        if(reviewView==1){
            c.fill(bx,by,bx+cell*8,by+cell*8,0xFF253747);
            String detail=r==null?"Сначала рассчитай этот ход.":r.label()+" / "+r.source()+"\n"+explain(r)+"\nPV: "+String.join(" ",r.pv().stream().limit(6).toList());
            c.drawWrappedTextWithShadow(textRenderer,Text.literal(detail),bx+5,by+7,cell*8-10,WHITE);
        }else if(reviewView==2){
            drawStatistics(c);
        }else if(reviewView==3){
            drawBoard(c,reviewBefore,false,null,null,Set.of());
            if(r!=null)drawBestArrow(c,r.best());
        }else {
            drawBoard(c,reviewBoard,false,ply.move(),null,Set.of());
            if(r!=null){
                if(ThemeConfig.badge())moveBadge(c,ply.move().getTo(),false,r.category());
                if(ThemeConfig.evalBar())drawEvalBar(c,ply.before().split(" ")[1].equals("w")?r.score():-r.score(),false);
            }
        }
        line(c,reviewView==3?"Позиция до хода":"Ход "+(reviewIndex+1)+"/"+review.moves().size()+"  "+ply.move(),panelX,by,WHITE);
        if(r!=null){
            line(c,r.label(),panelX,by+13,r.category().color);
            line(c,r.source()+" d"+r.depth()+"  "+eval(r.score()),panelX,by+26,WHITE);
            line(c,"Лучший: "+r.best(),panelX,by+39,MUTED);
            line(c,String.format(Locale.ROOT,"EP −%.2f",r.expectedLoss()),panelX,by+52,MUTED);
            if(height>325)c.drawWrappedTextWithShadow(textRenderer,Text.literal(explain(r)),panelX,by+155,panelW,MUTED);
        }else{
            line(c,"Оценка: не рассчитана",panelX,by+14,MUTED);
            line(c,"Готово: "+reviews.size()+"/"+review.moves().size(),panelX,by+28,ACCENT);
        }
        if(!analysisError.isBlank())line(c,"Ошибка анализа",panelX,by+53,0xFFFF8C8C);
        if(by+cell*8+14<height-18)line(c,"Оценка ChessMC (приблизительная)",bx,by+cell*8+5,MUTED);
    }
    private void drawStatistics(DrawContext c){
        int size=cell*8; c.fill(bx,by,bx+size,by+size,0xFF253747);
        var counts=new EnumMap<MoveCategory,Integer>(MoveCategory.class);double loss=0;
        List<ChessEngine.Review> snapshot=List.copyOf(reviews.values());
        for(var r:snapshot){counts.merge(r.category(),1,Integer::sum);loss+=r.expectedLoss();}
        int y=by+7;String title="Разбор: "+snapshot.size()+"/"+review.moves().size();line(c,title,bx+5,y,WHITE);
        int colWidth=size/2,rowH=Math.min(17,Math.max(12,(size-34)/6));
        var cats=MoveCategory.values();
        for(int i=0;i<cats.length;i++){
            MoveCategory cat=cats[i];int x=bx+5+(i/6)*colWidth,yy=y+16+(i%6)*rowH;
            c.fill(x,yy+1,x+4,yy+10,cat.color);
            String name=colWidth<100?cat.badge:cat.label;
            c.drawTextWithShadow(textRenderer,trim(name+" "+counts.getOrDefault(cat,0),colWidth-15),x+7,yy,cat.color);
        }
        if(!snapshot.isEmpty())line(c,String.format(Locale.ROOT,"Ср. потеря EP: %.2f",loss/snapshot.size()),bx+5,by+size-14,MUTED);
    }
    private void drawBestArrow(DrawContext c,String uci){
        if(uci==null||!uci.matches("[a-h][1-8][a-h][1-8][qrbn]?"))return;
        try{drawArrow(c,new Arrow(Square.valueOf(uci.substring(0,2).toUpperCase(Locale.ROOT)),Square.valueOf(uci.substring(2,4).toUpperCase(Locale.ROOT))),false,0xFF76D0C3);}
        catch(IllegalArgumentException ignored){}
    }
    private void drawEvalBar(DrawContext c,int whiteCp,boolean flip){
        int total=cell*8;double probability=MoveClassifier.expected(whiteCp);
        int filled=(int)(total*(flip?1-probability:probability));
        int top=flip?0xFFF3E7D3:0xFF182531,bottom=flip?0xFF182531:0xFFF3E7D3;
        c.fill(bx-15,by,bx-11,by+total,top);c.fill(bx-15,by+total-filled,bx-11,by+total,bottom);
    }
    private void moveBadge(DrawContext c,Square s,boolean flip,MoveCategory cat){
        int f=s.ordinal()%8,r=s.ordinal()/8;
        int x=bx+(flip?7-f:f)*cell,y=by+(flip?r:7-r)*cell;
        int w=Math.min(cell,Math.max(9,textRenderer.getWidth(cat.badge)+4)),h=Math.min(cell,11);
        int left=x+cell-w,top=y;
        c.fill(left,top,left+w,top+h,0xE8172533);c.fill(left,top,left+2,top+h,cat.color);
        if(w>=textRenderer.getWidth(cat.badge)+2)c.drawTextWithShadow(textRenderer,cat.badge,left+2,top+1,cat.color);
    }
    private String eval(int cp){if(Math.abs(cp)>99000)return cp>0?"мат +":"мат −";return String.format(Locale.ROOT,"%+.2f",cp/100.0);}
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
            PieceArt.draw(c,board.getPiece(s),x,y,cell,theme.style(),theme.scale());
            if(theme.legalDots()&&legal.contains(s)){
                int d=Math.max(2,cell/7), cx=x+cell/2,cy=y+cell/2;
                c.fill(cx-d,cy-d,cx+d,cy+d,BoardAppearance.alpha(theme.highlight(),205));
            }
        }
        if(tab==Tab.PLAY||tab==Tab.REVIEW||tab==Tab.PRACTICE)for(Arrow a:arrows)drawArrow(c,a,flip);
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
    @Override public boolean mouseClicked(Click click,boolean doubled){
        if(click.button()==0){arrows.clear();rightStart=null;}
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
        Square target=target(click,tab==Tab.PLAY&&flipped||tab==Tab.PRACTICE&&practiceFlip);
        if((tab==Tab.PLAY||tab==Tab.REVIEW||tab==Tab.PRACTICE)&&click.button()==1&&target!=null){rightStart=target;return true;}
        if(tab==Tab.PRACTICE&&variation!=null&&click.button()==0&&target!=null&&promotion.isEmpty()){
            var legal=variation.board().legalMoves();
            if(selected!=null){
                var choices=legal.stream().filter(m->m.getFrom()==selected&&m.getTo()==target).toList();
                if(choices.size()>1){promotion=choices;refresh();return true;}
                if(choices.size()==1){play(choices.getFirst());return true;}
            }
            selected=legal.stream().anyMatch(m->m.getFrom()==target)?target:null;
            return true;
        }
        if(tab==Tab.PLAY&&click.button()==0&&target!=null&&promotion.isEmpty()){
            arrows.clear();
            if(game.finished()||viewPly>=0)return true;
            if(!game.humanTurn()&&game.mode!=LocalGame.Mode.FRIEND){
                if(selected==null){
                    Piece piece=game.board.getPiece(target);
                    selected=piece!=Piece.NONE&&piece.name().startsWith(game.human.name())?target:null;
                }else{premoveFrom=selected;premoveTo=target;selected=null;}
                return true;
            }
            
            var legal=game.board.legalMoves();
            if(selected!=null){
                List<Move> choices=legal.stream().filter(m->m.getFrom()==selected&&m.getTo()==target).toList();
                if(choices.size()>1){promotion=choices;refresh();return true;}
                if(choices.size()==1){play(choices.getFirst());return true;}
            }
            selected=legal.stream().anyMatch(m->m.getFrom()==target)?target:null;
            return true;
        }
        return super.mouseClicked(click,doubled);
    }
    @Override public boolean mouseReleased(Click click){
        if(rightStart!=null&&click.button()==1){
            Square end=target(click,tab==Tab.PLAY&&flipped||tab==Tab.PRACTICE&&practiceFlip);
            if(end!=null){Arrow a=new Arrow(rightStart,end);if(!arrows.remove(a)&&arrows.size()<32)arrows.add(a);}
            rightStart=null;return true;
        }
        return super.mouseReleased(click);
    }
    private void play(Move move){
        if(tab==Tab.PRACTICE&&variation!=null){variation.play(move);selected=null;refresh();return;}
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
    @Override public void close(){game.stopClock();cancelBot();cancelLive();cancelAnalysis();if(profileTask!=null)profileTask.cancel(true);MinecraftClient.getInstance().setScreen(parent);}
    @Override public void removed(){game.stopClock();cancelBot();cancelLive();cancelAnalysis();if(profileTask!=null)profileTask.cancel(true);}
}
