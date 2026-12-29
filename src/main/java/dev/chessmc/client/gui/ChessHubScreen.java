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
    private Square selected, premoveFrom, premoveTo, rightStart,dragFrom,arrowPreview;
    private String dragFen="";
    private int dragX,dragY,mouseX,mouseY,holdDirection;
    private long nextRepeat;
    private boolean dragging,reviewSummary,whyExpanded,reviewBest;
    private int profileMode=0,profilePage=0;
    private List<GameArchive.Entry> localEntries=List.of();
    private List<GameArchive.Brilliant> brilliantEntries=List.of();
    private MaterialSummary material;
    private List<LocalGame.Ply> materialMoves=List.of();
    private int materialAt=-1;
    private String materialFen="";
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
    private List<String> archiveAccuracy=List.of();
    private String message="";
    private ReviewGame review;
    private int reviewIndex=0;
    private boolean customColors=false,analysisDisplay=false;
    private TextFieldWidget lightField,darkField,highlightField,arrowField;
    private final Board previewBoard=new Board();
    private final Board reviewBoard=new Board();
    private int reviewBoardIndex=-2;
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
        game.stopClock(); selected=null; promotion=List.of();arrows.clear();rightStart=null;clearDrag();holdDirection=0;whyExpanded=false;
        if(t!=Tab.PLAY){premoveFrom=premoveTo=null;cancelLive();}
        if(t!=Tab.APPEARANCE)customColors=false;
        tab=t; message=""; refresh();
    }
    private void layoutBoard() {
        int right=Math.max(132,Math.min(300,width*35/100));
        boolean gameView=tab==Tab.PLAY||tab==Tab.PRACTICE||tab==Tab.REVIEW;
        cell=Math.max(8,Math.min(100,Math.min((width-right-36)/8,(height-(gameView?(compact()?95:125):84))/8)));
        bx=Math.max(14,(width-(cell*8+right+14))/2); by=gameView?(compact()?60:73):60;
        panelX=bx+cell*8+14; panelW=Math.max(90,width-panelX-12);
    }
    private void homeButtons() {
        int w=Math.min(300,width-28),x=(width-w)/2,y=Math.max(51,(height-158)/2),half=(w-4)/2;
        if(compact()){
            button("Онлайн",x,y,half,()->switchTo(Tab.ONLINE));
            button("С ботом",x+half+4,y,half,()->openSetup(LocalGame.Mode.BOT));
            button("Вдвоём",x,y+23,half,()->openSetup(LocalGame.Mode.FRIEND));
            button("Разбор",x+half+4,y+23,half,()->switchTo(Tab.REVIEW));
            button("Оформление",x,y+46,half,()->switchTo(Tab.APPEARANCE));
            button("Движок",x+half+4,y+46,half,()->switchTo(Tab.ENGINE));
            button("Профиль",x,y+69,w,()->switchTo(Tab.PROFILE));return;
        }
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
        game.start(mode,level,side,minutes);game.botName=name;game.localName=client.getSession().getUsername();
        viewPly=-1;flipped=mode==LocalGame.Mode.BOT&&side==Side.BLACK;live=false;switchTo(Tab.PLAY);
    }
    private boolean compact(){return height<230;}
    private int controlY(){
        if(tab==Tab.REVIEW)return Math.max(moveTop()+13,height-(compact()?52:70));
        if(tab==Tab.PLAY&&game.finished())return Math.max(by+26,height-(compact()?76:110));
        return Math.max(by+26,height-88);
    }
    private int currentViewPly(){
        int n=game.history().size();return viewPly<0?n:Math.min(viewPly,n);
    }
    private void seekGame(int ply){
        int n=game.history().size();viewPly=ply>=n?-1:Math.max(0,ply);
        selected=null;promotion=List.of();premoveFrom=premoveTo=null;arrows.clear();rightStart=null;clearDrag();refresh();
    }
    private void seekPractice(int ply){
        if(variation==null)return;
        variation.seek(ply);selected=null;promotion=List.of();arrows.clear();rightStart=null;clearDrag();refresh();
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
    private List<Move> orderedPromotions(){
        return promotion.stream().sorted(Comparator.comparingInt(m->{String n=m.getPromotion().name();return n.endsWith("QUEEN")?0:n.endsWith("ROOK")?1:n.endsWith("BISHOP")?2:3;})).toList();
    }
    private int promoteX(){return sx(promotion.getFirst().getTo(),boardFlip())-cell/2;}
    private int promoteY(){int y=sy(promotion.getFirst().getTo(),boardFlip())-cell/2;return y<=by+cell?y:y-3*cell;}
    private boolean promoteDown(){return sy(promotion.getFirst().getTo(),boardFlip())<by+4*cell;}
    private void drawPromotion(DrawContext c){
        int x=promoteX(),y=promoteY();var list=orderedPromotions();
        c.fill(bx,by,bx+cell*8,by+cell*8,0x77000000);
        for(int i=0;i<list.size();i++){
            int row=promoteDown()?i:list.size()-1-i,yy=y+row*cell;
            c.fill(x,yy,x+cell,yy+cell,0xFFF1E9D5);
            if(mouseX>=x&&mouseX<x+cell&&mouseY>=yy&&mouseY<yy+cell)c.fill(x,yy,x+cell,yy+cell,0xFFA4B68E);
            PieceArt.draw(c,list.get(i).getPromotion(),x,yy,cell,ThemeConfig.appearance().style(),94);
        }
        c.drawStrokedRectangle(x,y,cell,cell*list.size(),0xFF8FA982);
    }
    private boolean choosePromotion(Click click){
        if(promotion.isEmpty()||click.button()!=0)return false;
        var list=orderedPromotions();int x=promoteX(),y=promoteY();
        int row=(int)(click.y()-y)/cell;
        boolean inside=click.x()>=x&&click.x()<x+cell&&click.y()>=y&&click.y()<y+cell*list.size();
        Move move=inside?list.get(promoteDown()?row:list.size()-1-row):null;
        promotion=List.of();selected=null;clearDrag();
        if(move!=null)play(move);else refresh();
        return true;
    }
    private void playButtons(){
        int y=controlY(),w=panelW,half=(w-4)/2;
        if(!promotion.isEmpty())return;
        timelineButtons(game.history().size(),currentViewPly(),this::seekGame);
        if(game.finished()){
            var st=ONLINE.state();
            String rem=st==null?"none":st.rematch();
            String remLabel="sent".equals(rem)?"Отмена реванша":"received".equals(rem)?"Принять реванш":"Реванш";
            if(compact()){
                if(game.mode!=LocalGame.Mode.ONLINE||st!=null)button(remLabel,panelX,y+22,half,this::rematch);
                button("Новая",panelX+half+4,y+22,half,this::newGameMenu);
                if(!game.history().isEmpty())button("Разбор",panelX,y+44,half,()->openReview(ReviewGame.local(game)));
                button("Вариант",panelX+half+4,y+44,half,this::continueGamePosition);
            }else{
                if(game.mode!=LocalGame.Mode.ONLINE||st!=null)button(remLabel,panelX,y+22,w,this::rematch);
                button("Новая",panelX,y+44,half,this::newGameMenu);
                if(!game.history().isEmpty())button("Разбор",panelX+half+4,y+44,half,()->openReview(ReviewGame.local(game)));
                button("Продолжить самому",panelX,y+66,w,this::continueGamePosition);
            }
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
            
        }
    }
    private void practiceButtons(){
        if(variation==null)return;
        if(!promotion.isEmpty())return;
        int y=controlY(),w=panelW,half=(w-4)/2;
        timelineButtons(variation.moves().size(),variation.cursor(),this::seekPractice);
        button("Перевернуть",panelX,y+22,half,()->{practiceFlip=!practiceFlip;selected=null;});
        
        button("К исходной партии",panelX,y+44,w,()->switchTo(variationReturn));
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
    private int profileRowTop(){return profileMode==2?126:91;}
    private int profileRows(){return Math.max(1,(height-profileRowTop()-52)/27);}
    private int profileCount(){return profileMode==0?localEntries.size():profileMode==1?brilliantEntries.size():archive.size();}
    private void profileButtons(){
        int w=(width-36)/3;
        String[] labels={"Мои партии","Бриллианты","Chess.com"};
        for(int i=0;i<3;i++){int mode=i;button((profileMode==i?"• ":"")+labels[i],12+i*(w+4),53,w,()->{profileMode=mode;profilePage=0;refresh();});}
        if(profileMode==0)localEntries=GameArchive.entries();
        if(profileMode==1)brilliantEntries=GameArchive.brilliants();
        if(profileMode==2){
            archiveAccuracy=archive.stream().map(g->GameArchive.accuracy(g.pgn())).toList();
            username=field("Публичный ник",usernameDraft,12,80,width-118,25);
            button("Найти",width-100,80,88,this::fetchProfile);
        }
        if(profileMode==0)button("Импорт записи",(width-112)/2,height-44,112,this::importPgn);
        int count=profileCount(),rows=profileRows(),pages=Math.max(1,(count+rows-1)/rows);
        profilePage=Math.max(0,Math.min(profilePage,pages-1));
        if(pages>1){
            button("<",12,height-44,36,()->{profilePage=Math.max(0,profilePage-1);refresh();});
            button(">",width-48,height-44,36,()->{profilePage=Math.min(pages-1,profilePage+1);refresh();});
        }
    }
    private void openProfileRow(int index){
        if(index<0||index>=profileCount())return;
        try{
            if(profileMode==0)openReview(GameArchive.open(localEntries.get(index).path()));
            else if(profileMode==1){var b=brilliantEntries.get(index);openReviewAt(ReviewGame.parse(b.pgn(),b.players()),b.index());}
            else{var g=archive.get(index);openReview(ReviewGame.parse(g.pgn(),g.white()+" — "+g.black()));}
        }catch(Exception e){message="Не удалось открыть партию: "+safeError(e);}
    }
    private void fetchProfile() {
        if(profileTask!=null) return;
        usernameDraft=username.getText().trim(); String nick=usernameDraft;
        if(nick.isBlank()){profile=null;archive=List.of();ThemeConfig.setPublicUsername("");refresh();return;}
        message="Загрузка публичных данных…"; profile=null; archive=List.of(); refresh();
        profileTask=WORK.submit(()->{
            PublicPlayerProfile p=ChessComPublicApi.fetchProfile(nick);
            try {return new ProfileResult(p,ChessComPublicApi.fetchRecentGames(nick),"");}
            catch(Exception e){return new ProfileResult(p,List.of(),"Архив недоступен: "+safeError(e));}
        });
    }
    private void pollProfile() {
        if(profileTask==null||!profileTask.isDone())return;
        try { var r=profileTask.get(); profile=r.profile;archive=r.games;profilePage=0;ThemeConfig.setPublicUsername(profile.username());
            message=r.error.isBlank()?"Публичные данные загружены":r.error;
        } catch(Exception e) { message="Ошибка: "+safeError(e); }
        profileTask=null;
        if(tab==Tab.PROFILE)refresh();
    }
    private void reviewButtons(){
        if(review==null){
            button("История партий",16,82,width-32,()->{profileMode=0;profilePage=0;switchTo(Tab.PROFILE);});
            if(game.finished()&&!game.history().isEmpty())button("Последняя партия",16,108,width-32,()->openReview(ReviewGame.local(game)));
            button("Импорт записи партии",16,134,width-32,this::importPgn);
            return;
        }
        if(reviewSummary){
            int w=(width-36)/2;
            button("К ходам",12,height-43,w,()->{reviewSummary=false;refresh();});
            button("Копировать запись",16+w,height-43,w,()->{client.keyboard.setClipboard(review.pgn());message="Запись партии скопирована";});
            return;
        }
        if(review.moves().isEmpty())return;
        int y=controlY(),half=(panelW-4)/2;
        timelineButtons(review.moves().size(),reviewIndex+1,this::seekReview);
        button("Итоги",panelX,y+22,half,()->{reviewSummary=true;whyExpanded=false;refresh();});
        button("Вариант",panelX+half+4,y+22,half,()->{
            String fen=PositionLine.fenAt(review.moves(),review.moves().getFirst().before(),reviewIndex+(reviewBest?0:1));
            startVariation(fen,Tab.REVIEW,false);
        });
    }
    private void importPgn() {
        try {openReview(ReviewGame.parse(client.keyboard.getClipboard(),"Импорт PGN"));message="Запись загружена; анализ запускается автоматически";}
        catch(RuntimeException e){message="Не удалось прочитать запись: "+safeError(e);}
    }
    private void loadReview(ReviewGame data) {
        cancelAnalysis(); reviews.clear(); review=data; reviewSummary=false;whyExpanded=false;reviewBest=false;reviewIndex=0; reviewBoardIndex=-2; analysisError="";
    }
    /** Opens a review and immediately starts analysing every ply in the background. */
    private void openReview(ReviewGame data) {
        openReviewAt(data,0);
    }
    private void openReviewAt(ReviewGame data,int index){
        loadReview(data);
        reviewIndex=Math.max(0,Math.min(index,data.moves().size()-1));
        switchTo(Tab.REVIEW);
        if(!data.moves().isEmpty())runReview(true);
    }
    private void seekReview(int ply){
        if(review==null)return;
        reviewIndex=Math.max(-1,Math.min(review.moves().size()-1,ply-1));
        arrows.clear();rightStart=null;whyExpanded=false;reviewBest=false;refresh();
    }
    private void cancelAnalysis() {
        synchronized(reviews){analysisGeneration++;}
        if(analysis!=null){analysis.cancel(true);analysis=null;}
    }
    private void runReview(boolean all) {
        if(review==null||analysis!=null&&!analysis.isDone())return;
        if(onlineInProgress()){message="Разбор доступен после сетевой партии.";return;}
        var plies=review.moves(); int first=Math.max(0,reviewIndex),to=plies.size();
        int generation=++analysisGeneration; analysisError="";
        analysis=WORK.submit(()->{
            try {
                for(int n=0;n<to;n++){
                    int i=n==0?first:n<=first?n-1:n;
                    if(Thread.currentThread().isInterrupted()||generation!=analysisGeneration)return;
                    if(reviews.containsKey(i))continue;
                    var ply=plies.get(i);var r=ChessEngine.review(ply.before(),ply.move());
                    synchronized(reviews){if(generation==analysisGeneration)reviews.put(i,r);}
                }
            } catch(CancellationException ignored){} catch(Exception e){synchronized(reviews){if(generation==analysisGeneration)analysisError=safeError(e);}}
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
        if(analysis!=null&&analysis.isDone()){
            analysis=null;
            if(review!=null&&reviews.size()==review.moves().size()&&!review.moves().isEmpty())GameArchive.saveReview(review,Map.copyOf(reviews));
            if(tab==Tab.REVIEW)refresh();
        }
        if(tab==Tab.REVIEW&&review!=null&&analysis==null&&reviews.size()<review.moves().size()&&analysisError.isBlank()&&!onlineInProgress())runReview(true);
        mouseX=mx;mouseY=my;tickHeld();
        Board active=inputBoard();
        if(dragFrom!=null){
            if(active==null||!dragFen.equals(active.getFen()))clearDrag();
            else if(Math.abs(mx-dragX)+Math.abs(my-dragY)>3)dragging=true;
        }
        arrowPreview=rightStart==null?null:target(mx,my,boardFlip());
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
        if(dragging&&dragFrom!=null&&active!=null)PieceArt.draw(c,active.getPiece(dragFrom),mx-cell/2,my-cell/2,cell,ThemeConfig.appearance().style(),ThemeConfig.appearance().scale());
        if(!promotion.isEmpty()&&(tab==Tab.PLAY||tab==Tab.PRACTICE))drawPromotion(c);
        if(tab==Tab.REVIEW&&whyExpanded&&!reviewSummary&&review!=null&&reviewIndex>=0)drawWhy(c);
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
    private MaterialSummary material(List<LocalGame.Ply> hist,int at,String fen){
        if(material==null||materialAt!=at||!materialFen.equals(fen)||!materialMoves.equals(hist)){
            material=MaterialSummary.of(hist,at,fen);materialAt=at;materialFen=fen;materialMoves=List.copyOf(hist);
        }
        return material;
    }
    private void drawPlayer(DrawContext c,Side side,int y,String name,String time,MaterialSummary material,boolean active){
        int size=15,bw=cell*8,tw=time.isEmpty()?0:textRenderer.getWidth(time)+7;
        BlockAvatar.draw(c,name,bx,y,size);
        c.drawTextWithShadow(textRenderer,trim(name,compact()&&y<by?Math.min(bw/3,bw-size-tw-8):bw-size-tw-8),bx+size+4,y+3,WHITE);
        if(tw>0){
            c.fill(bx+bw-tw,y,bx+bw,y+14,active?0xFF515653:0xFF303335);
            c.drawTextWithShadow(textRenderer,time,bx+bw-textRenderer.getWidth(time)-3,y+3,WHITE);
        }
        var captured=material.captures(side);
        int advantage=material.advantage(side),reserve=advantage>0?textRenderer.getWidth("+"+advantage)+5:0;
        int available=bw-reserve;
        int step=captured.isEmpty()?12:Math.max(3,Math.min(12,(available-12)/Math.max(1,captured.size()-1)));
        int x=bx,cy=y+15;
        if(compact()&&y<by){cy=y;int nameW=Math.min(bw/3,textRenderer.getWidth(name)+4);x=bx+size+nameW;available=Math.max(0,bw-tw-reserve);step=Math.max(3,Math.min(10,(bx+available-x-12)/Math.max(1,captured.size()-1)));}
        for(Piece piece:captured){
            if(x+12>bx+available)break;
            PieceArt.draw(c,piece,x,cy,12,ThemeConfig.appearance().style(),100);x+=step;
        }
        if(advantage>0)c.drawTextWithShadow(textRenderer,"+"+advantage,Math.max(bx,Math.min(bx+bw-reserve-(compact()&&y<by?tw:0),x+(captured.isEmpty()?0:8))),cy+2,ACCENT);
    }
    private void drawPlay(DrawContext c) {
        var hist=game.history();int at=currentViewPly();
        Move last=at==0?null:hist.get(at-1).move();
        Board board=viewedGameBoard();
        Set<Square> legal=new HashSet<>();
        if(viewPly<0&&selected!=null&&game.humanTurn())for(Move m:board.legalMoves())if(m.getFrom()==selected)legal.add(m.getTo());
        drawBoard(c,board,flipped,last,viewPly<0?selected:null,legal);
        var score=material(hist,at,board.getFen());
        Side top=flipped?Side.WHITE:Side.BLACK,bottom=flipped?Side.BLACK:Side.WHITE;
        drawPlayer(c,top,by-(compact()?15:28),nameOf(top),clock(top),score,game.board.getSideToMove()==top&&!game.finished());
        drawPlayer(c,bottom,by+cell*8+12,nameOf(bottom),clock(bottom),score,game.board.getSideToMove()==bottom&&!game.finished());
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
    private int moveTop(){return by+(tab==Tab.REVIEW?(compact()?43:63):14);}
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
                ChessEngine.Review evaluation=tab==Tab.REVIEW?reviews.get(i):tab==Tab.PLAY&&i==liveCompletedIndex?liveResult:null;
                if(evaluation!=null)BadgeArt.draw(c,evaluation.category(),x+column-12,y+1,10);
                c.drawTextWithShadow(textRenderer,trim(san,column-(evaluation==null?3:14)),x+2,y+2,WHITE);
            }
        }
        if(hist.isEmpty())c.drawTextWithShadow(textRenderer,"Ходов пока нет",panelX+4,top+3,MUTED);
    }
    private boolean clickMoveList(Click click){
        if((tab!=Tab.PLAY&&tab!=Tab.PRACTICE&&tab!=Tab.REVIEW)||tab==Tab.REVIEW&&(review==null||reviewSummary)||!promotion.isEmpty()||click.x()<panelX+28||click.x()>=panelX+panelW||click.y()<moveTop()||click.y()>=moveTop()+moveRows()*12)return false;
        if(tab==Tab.PRACTICE&&variation==null)return false;
        var hist=tab==Tab.REVIEW?review.moves():tab==Tab.PRACTICE?variation.moves():game.history();
        int at=tab==Tab.REVIEW?reviewIndex+1:tab==Tab.PRACTICE?variation.cursor():currentViewPly();
        int offset=startBlack(hist),row=firstMoveRow(hist.size(),at,offset)+(int)(click.y()-moveTop())/12;
        int col=click.x()>=panelX+28+(panelW-28)/2?1:0;
        int item=row*2+col-offset;
        if(item>=0&&item<hist.size()){if(tab==Tab.REVIEW)seekReview(item+1);else if(tab==Tab.PRACTICE)seekPractice(item+1);else seekGame(item+1);}
        return true;
    }
    private String clock(Side side) {
        if(game.minutes==0)return "∞";
        long sec=(game.clock(side)+999)/1000; return String.format(Locale.ROOT,"%d:%02d",sec/60,sec%60);
    }
    private void drawProfile(DrawContext c){
        if(profileMode==0)line(c,"Игроки / результат / точность белых и чёрных",12,79,MUTED);
        else if(profileMode==1)line(c,"Бриллианты из завершённых разборов ChessMC",12,79,MUTED);
        else if(profile!=null)line(c,"@"+profile.username()+"  •  Bullet "+rating(profile.bulletRating())+"  Blitz "+rating(profile.blitzRating())+"  Rapid "+rating(profile.rapidRating()),12,108,ACCENT);
        int rows=profileRows(),count=profileCount(),top=profileRowTop();
        if(count==0){line(c,profileMode==1?"Пока нет найденных бриллиантов":profileMode==0?"Пока нет сохранённых партий":"Введи публичный ник Chess.com",12,top+6,MUTED);return;}
        for(int i=0;i<rows;i++){
            int index=profilePage*rows+i;if(index>=count)break;
            int y=top+i*27;
            c.fill(12,y,width-12,y+25,i%2==0?0xFF303436:0xFF292D30);
            String players,detail,right="";
            if(profileMode==0){
                var e=localEntries.get(index);players=e.white()+" — "+e.black();detail=e.date()+" • "+e.time();right=e.result()+"  |  "+e.accuracy();
                BlockAvatar.draw(c,e.black(),16,y+3,19);
            }else if(profileMode==1){
                var e=brilliantEntries.get(index);players=e.san()+"  •  "+e.players();detail="Полуход "+(e.index()+1);right="!!";
                BadgeArt.draw(c,MoveCategory.BRILLIANT,16,y+3,19);
            }else{
                var e=archive.get(index);players=e.white()+" — "+e.black();detail=java.time.Instant.ofEpochSecond(e.endTime()).atZone(java.time.ZoneId.systemDefault()).toLocalDate()+" • "+e.timeClass();right=GameArchive.tag(e.pgn(),"Result","*")+"  |  "+(index<archiveAccuracy.size()?archiveAccuracy.get(index):"— / —");
                BlockAvatar.draw(c,e.black(),16,y+3,19);
            }
            int rw=textRenderer.getWidth(right);
            c.drawTextWithShadow(textRenderer,trim(players,width-59-rw),40,y+3,WHITE);
            c.drawTextWithShadow(textRenderer,trim(detail,width-59),40,y+14,MUTED);
            c.drawTextWithShadow(textRenderer,right,width-18-rw,y+3,ACCENT);
        }
        if(count>rows&&profileMode!=0)c.drawCenteredTextWithShadow(textRenderer,(profilePage+1)+"/"+((count+rows-1)/rows),width/2,height-38,MUTED);
    }
    private static String rating(Integer n){return n==null?"—":n.toString();}
    private String explain(ChessEngine.Review r){return ThemeConfig.russian()?r.explanation():r.explanationEn();}
    private String categoryLabel(MoveCategory cat){return ThemeConfig.russian()?cat.russian:cat.label;}
    private void wrapped(DrawContext c,String text,int x,int y,int max,int rows,int color){
        String rest=text;
        for(int i=0;i<rows&&!rest.isEmpty();i++){
            String part=trim(rest,max);
            if(part.isEmpty())break;
            if(part.length()<rest.length()){int space=part.lastIndexOf(' ');if(space>0)part=part.substring(0,space);}
            String tail=rest.substring(part.length()).stripLeading();
            if(i==rows-1&&!tail.isEmpty())part=trim(part+"…",max);
            c.drawTextWithShadow(textRenderer,part,x,y+i*10,color);
            rest=tail;
        }
    }
    private void drawReview(DrawContext c){
        if(review==null){line(c,"Разбор завершённых партий",16,65,WHITE);line(c,"Импорт: вставь запись партии из буфера",16,161,MUTED);return;}
        if(review.moves().isEmpty()){line(c,"В партии нет ходов",16,65,MUTED);return;}
        if(reviewSummary){drawStatistics(c);return;}
        var hist=review.moves();
        if(reviewBoardIndex!=reviewIndex){reviewBoard.loadFromFen(PositionLine.fenAt(hist,hist.getFirst().before(),reviewIndex+1));reviewBoardIndex=reviewIndex;}
        LocalGame.Ply ply=reviewIndex<0?null:hist.get(reviewIndex);
        ChessEngine.Review r=reviews.get(reviewIndex);
        Board shown=reviewBoard;
        if(reviewBest&&ply!=null){if(!ply.before().equals(historyFen)){historyBoard.loadFromFen(ply.before());historyFen=ply.before();}shown=historyBoard;}
        drawBoard(c,shown,false,reviewBest||ply==null?null:ply.move(),null,Set.of());
        if(reviewBest&&r!=null)drawBestArrow(c,r.best());
        var score=material(hist,reviewIndex+(reviewBest?0:1),shown.getFen());
        drawPlayer(c,Side.BLACK,by-(compact()?15:28),GameArchive.tag(review.pgn(),"Black","Чёрные"),"",score,false);
        drawPlayer(c,Side.WHITE,by+cell*8+12,GameArchive.tag(review.pgn(),"White","Белые"),"",score,false);
        if(r!=null&&ply!=null){
            if(!reviewBest&&ThemeConfig.badge())moveBadge(c,ply.move().getTo(),false,r.category());
            if(ThemeConfig.evalBar())drawEvalBar(c,ply.before().split(" ")[1].equals("w")?(reviewBest?r.bestScore():r.score()):-(reviewBest?r.bestScore():r.score()),false);
            BadgeArt.draw(c,r.category(),panelX,by,15);
            c.drawTextWithShadow(textRenderer,trim(reviewBest?"Лучший вариант":categoryLabel(r.category()),panelW-18),panelX+18,by+3,WHITE);
            c.drawTextWithShadow(textRenderer,"Почему?  ↗",panelX,by+17,ACCENT);
            wrapped(c,explain(r),panelX,by+28,panelW,compact()?1:3,MUTED);
        }else{
            line(c,reviewIndex<0?"Начальная позиция":"Анализ хода…",panelX,by,WHITE);
            line(c,"Готово "+reviews.size()+"/"+hist.size(),panelX,by+15,ACCENT);
            if(!analysisError.isBlank())wrapped(c,"Ошибка анализа: "+analysisError,panelX,by+27,panelW,3,0xFFFF8C8C);
            else if(onlineInProgress())wrapped(c,"Разбор после сетевой партии.",panelX,by+27,panelW,3,MUTED);
        }
        drawMoveList(c,hist,reviewIndex+1);
        if(reviews.size()<hist.size())c.fill(panelX,moveTop()-4,panelX+panelW*reviews.size()/hist.size(),moveTop()-2,ACCENT);
    }
    private void drawWhy(DrawContext c){
        var r=reviews.get(reviewIndex);if(r==null)return;
        int x=12,y=49,w=width-24,h=Math.min(height-60,112);
        c.fill(x,y,x+w,y+h,0xFF30363B);c.drawStrokedRectangle(x,y,w,h,0xFF758B7F);
        BadgeArt.draw(c,r.category(),x+8,y+7,18);
        line(c,categoryLabel(r.category()),x+32,y+11,WHITE);
        wrapped(c,explain(r),x+9,y+30,w-18,Math.max(1,(h-51)/10),WHITE);
        String action=ThemeConfig.bestArrow()?(reviewBest?"Вернуться к ходу":"Показать лучший вариант"):"Закрыть";
        c.fill(x+5,y+h-20,x+w-5,y+h-4,0xFF46594C);
        c.drawCenteredTextWithShadow(textRenderer,action,width/2,y+h-16,WHITE);
    }
    private void drawStatistics(DrawContext c){
        var white=ReviewSummary.of(review.moves(),reviews,Side.WHITE);var black=ReviewSummary.of(review.moves(),reviews,Side.BLACK);
        boolean complete=reviews.size()==review.moves().size();
        int x=12,w=width-24,half=w/2;
        line(c,"Итог партии: "+GameArchive.tag(review.pgn(),"Result","*"),x,52,WHITE);
        line(c,complete?"Точность ChessMC (%)":"Анализ "+reviews.size()+"/"+review.moves().size(),x,65,ACCENT);
        c.fill(x,79,x+w,compact()?91:105,PANEL);
        c.drawCenteredTextWithShadow(textRenderer,"Белые  "+(complete?white.accuracyText():"…"),x+half/2,compact()?80:88,WHITE);
        c.drawCenteredTextWithShadow(textRenderer,"Чёрные  "+(complete?black.accuracyText():"…"),x+half+half/2,compact()?80:88,WHITE);
        var cats=MoveCategory.values();int per=compact()?4:6,cols=compact()?3:2,cwCell=w/cols;int rh=Math.max(10,Math.min(17,(height-151)/per));
        for(int i=0;i<cats.length;i++){
            var cat=cats[i];int xx=x+(i/per)*cwCell,yy=(compact()?94:109)+(i%per)*rh;
            BadgeArt.draw(c,cat,xx+1,yy,Math.min(12,rh));
            String counts=white.categories().getOrDefault(cat,0)+" / "+black.categories().getOrDefault(cat,0);
            int cw=textRenderer.getWidth(counts);
            c.drawTextWithShadow(textRenderer,trim(compact()?cat.badge:categoryLabel(cat),cwCell-cw-22),xx+15,yy+1,WHITE);
            c.drawTextWithShadow(textRenderer,counts,xx+cwCell-cw-4,yy+1,MUTED);
        }
        if(height>=235)line(c,"Слева/справа: белые/чёрные. Независимая оценка.",x,height-56,MUTED);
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
        int size=Math.max(9,Math.min(21,cell/2+3));
        BadgeArt.draw(c,cat,sx(s,flip)+cell/2-size,sy(s,flip)-cell/2,size);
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
            if(!(dragging&&dragFrom==s&&(tab==Tab.PLAY||tab==Tab.PRACTICE)))PieceArt.draw(c,board.getPiece(s),x,y,cell,theme.style(),theme.scale());
            if(theme.legalDots()&&legal.contains(s)){
                int d=Math.max(2,cell/7), cx=x+cell/2,cy=y+cell/2;
                c.fill(cx-d,cy-d,cx+d,cy+d,BoardAppearance.alpha(theme.highlight(),205));
            }
        }
        if(tab==Tab.PLAY||tab==Tab.REVIEW||tab==Tab.PRACTICE)for(Arrow a:arrows)drawArrow(c,a,flip);
        if(rightStart!=null&&arrowPreview!=null&&(tab==Tab.PLAY||tab==Tab.REVIEW||tab==Tab.PRACTICE))drawArrow(c,new Arrow(rightStart,arrowPreview),flip);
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
    private boolean boardFlip(){return tab==Tab.PLAY&&flipped||tab==Tab.PRACTICE&&practiceFlip;}
    private Square target(Click click,boolean flip){return target(click.x(),click.y(),flip);}
    private Square target(double x,double y,boolean flip){
        if(x<bx||x>=bx+cell*8||y<by||y>=by+cell*8)return null;
        return square((int)((x-bx)/cell),(int)((y-by)/cell),flip);
    }
    private Board inputBoard(){
        if(tab==Tab.PRACTICE&&variation!=null)return variation.board();
        if(tab==Tab.PLAY&&!game.finished()&&viewPly<0)return game.board;
        return null;
    }
    private void clearDrag(){dragFrom=null;dragging=false;dragFen="";}
    private boolean isOwnOrigin(Board board,Square s){
        if(tab==Tab.PLAY&&!game.humanTurn()&&game.mode!=LocalGame.Mode.FRIEND)
            return board.getPiece(s)!=Piece.NONE&&board.getPiece(s).name().startsWith(game.human.name());
        return board.legalMoves().stream().anyMatch(m->m.getFrom()==s);
    }
    private boolean attemptMove(Square from,Square to){
        Board board=inputBoard();
        if(board==null||from==null||to==null||from==to)return false;
        if(tab==Tab.PLAY&&!game.humanTurn()&&game.mode!=LocalGame.Mode.FRIEND){
            if(!isOwnOrigin(board,from)||isOwnOrigin(board,to))return false;
            premoveFrom=from;premoveTo=to;selected=null;return true;
        }
        var choices=board.legalMoves().stream().filter(m->m.getFrom()==from&&m.getTo()==to).toList();
        if(choices.size()>1){promotion=choices;clearDrag();refresh();return true;}
        if(choices.size()==1){clearDrag();play(choices.getFirst());return true;}
        return false;
    }
    private void timelineStep(int dir){
        if(tab==Tab.PLAY)seekGame(currentViewPly()+dir);
        else if(tab==Tab.PRACTICE&&variation!=null)seekPractice(variation.cursor()+dir);
        else if(tab==Tab.REVIEW&&review!=null&&!reviewSummary)seekReview(reviewIndex+1+dir);
    }
    private void tickHeld(){
        if(holdDirection==0||System.nanoTime()<nextRepeat)return;
        nextRepeat=System.nanoTime()+110_000_000L;timelineStep(holdDirection);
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
        if(click.button()==0){
            arrows.clear();rightStart=null;
            if(whyExpanded){
                int end=49+Math.min(height-60,112);
                if(ThemeConfig.bestArrow()&&click.y()>=end-20&&click.y()<end-4&&click.x()>=17&&click.x()<width-17)reviewBest=!reviewBest;
                whyExpanded=false;return true;
            }
            if(choosePromotion(click))return true;
        }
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
        if(click.button()==0&&tab==Tab.PROFILE&&click.x()>=12&&click.x()<width-12&&click.y()>=profileRowTop()&&click.y()<profileRowTop()+profileRows()*27){
            openProfileRow(profilePage*profileRows()+(int)(click.y()-profileRowTop())/27);return true;
        }
        if(click.button()==0&&tab==Tab.REVIEW&&review!=null&&!reviewSummary&&reviews.containsKey(reviewIndex)&&click.x()>=panelX&&click.x()<panelX+panelW&&click.y()>=by+16&&click.y()<moveTop()){
            whyExpanded=true;return true;
        }
        boolean timeline=tab==Tab.PLAY||tab==Tab.PRACTICE&&variation!=null||tab==Tab.REVIEW&&review!=null&&!review.moves().isEmpty()&&!reviewSummary;
        if(click.button()==0&&timeline&&click.x()>=panelX&&click.x()<panelX+panelW&&click.y()>=controlY()&&click.y()<controlY()+20){
            int col=Math.min(3,(int)((click.x()-panelX)*4/panelW));
            if(col==1||col==2){holdDirection=col==1?-1:1;nextRepeat=System.nanoTime()+350_000_000L;timelineStep(holdDirection);return true;}
        }
        if(click.button()==0&&clickMoveList(click))return true;
        Square target=target(click,boardFlip());
        if((tab==Tab.PLAY||tab==Tab.REVIEW&&!reviewSummary&&review!=null||tab==Tab.PRACTICE)&&click.button()==1&&target!=null){rightStart=target;return true;}
        if(click.button()==0&&target!=null&&(tab==Tab.PLAY||tab==Tab.PRACTICE)){
            Board board=inputBoard();clearDrag();
            if(board==null)return true;
            if(selected!=null&&attemptMove(selected,target))return true;
            if(isOwnOrigin(board,target)){
                selected=target;dragFrom=target;dragFen=board.getFen();dragX=(int)click.x();dragY=(int)click.y();dragging=false;
            }else{selected=null;premoveFrom=premoveTo=null;}
            return true;
        }
        return super.mouseClicked(click,doubled);
    }
    @Override public boolean mouseReleased(Click click){
        if(click.button()==0&&holdDirection!=0){holdDirection=0;return true;}
        if(rightStart!=null&&click.button()==1){
            Square end=target(click,boardFlip());
            if(end!=null){Arrow a=new Arrow(rightStart,end);if(!arrows.remove(a)&&arrows.size()<32)arrows.add(a);}
            rightStart=null;return true;
        }
        if(click.button()==0&&dragFrom!=null){
            Square from=dragFrom,to=target(click,boardFlip());
            Board board=inputBoard();boolean same=board!=null&&dragFen.equals(board.getFen());
            clearDrag();if(same&&to!=null&&to!=from)attemptMove(from,to);return true;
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
    @Override public void close(){game.stopClock();holdDirection=0;clearDrag();cancelBot();cancelLive();cancelAnalysis();if(profileTask!=null)profileTask.cancel(true);MinecraftClient.getInstance().setScreen(parent);}
    @Override public void removed(){game.stopClock();holdDirection=0;clearDrag();cancelBot();cancelLive();cancelAnalysis();if(profileTask!=null)profileTask.cancel(true);}
}
