package dev.blockknight.client.gui;

import com.github.bhlangonijr.chesslib.*;
import com.github.bhlangonijr.chesslib.move.Move;
import dev.blockknight.client.api.ChessComPublicApi;
import dev.blockknight.client.api.PublicPlayerProfile;
import dev.blockknight.client.BlockKnightClient;
import dev.blockknight.client.chess.*;
import dev.blockknight.client.config.*;
import dev.blockknight.client.online.*;
import net.minecraft.client.gui.PlayerSkinDrawer;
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
    private enum Tab { HOME, PLAY, SETUP, ONLINE, PROFILE, REVIEW, ENGINE, APPEARANCE }
    private static final int BG=0xFF101923, PANEL=0xFF1C2B38, WHITE=0xFFF2F5F8, MUTED=0xFFAFBFCD, ACCENT=0xFFF0B76E;
    private static final ExecutorService WORK = Executors.newFixedThreadPool(3, runnable -> {
        Thread t = new Thread(runnable,"BlockKnight worker"); t.setDaemon(true); return t;
    });

    private final Screen parent;
    private final LocalGame game;
    private Tab tab=Tab.HOME;
    private int bx,by,cell,panelX,panelW;
    private static final OnlineClient ONLINE=new OnlineClient();
    private static final String[] BOTS={"BlockKnight", "ItzRealMe", "Swight", "coldified", "Flowtives", "sweatgod", "Marlowww"};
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
    private boolean openedOnline=false;
    private String presenceUiSignature="";
    private int onlineMinutes=5;
    private int onlinePly=-1;
    private String onlinePhase="";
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
        super(Text.literal("BlockKnight"));
        this.parent=parent; this.game=game;
        nextMode=game.mode==LocalGame.Mode.ONLINE?LocalGame.Mode.BOT:game.mode; nextLevel=game.level; nextSide=game.human; nextMinutes=game.minutes;
        flipped=game.mode!=LocalGame.Mode.FRIEND && game.human==Side.BLACK;
        if(ONLINE.state()!=null&&game.mode!=LocalGame.Mode.ONLINE)tab=Tab.ONLINE;
        if(ONLINE.state()!=null&&game.mode==LocalGame.Mode.ONLINE){tab=Tab.PLAY;openedOnline=true;onlinePhase="playing";onlinePly=game.history().size();}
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
        }
        presenceUiSignature = presenceSignature();
    }
    private String presenceSignature() {
        var presence = BlockKnightClient.PRESENCE;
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
        game.stopClock(); selected=null; promotion=List.of();
        if(t!=Tab.PLAY){premoveFrom=premoveTo=null;cancelLive();}
        if(t!=Tab.APPEARANCE)customColors=false;
        tab=t; message=""; refresh();
    }
    private void layoutBoard() {
        // Keep the layout usable at high Minecraft GUI scale (e.g. 320x240).
        int right=Math.max(112,Math.min(220,width/3));
        cell=Math.max(11,Math.min(49,Math.min((width-right-40)/8,(height-84)/8)));
        bx=Math.max(19,(width-(cell*8+right+20))/2); by=60;
        panelX=bx+cell*8+14; panelW=Math.max(90,width-panelX-12);
    }
    private void homeButtons() { /* Home cards are custom-rendered and handled in mouseClicked. */ }
    private void startQuickGame() {
        if(ONLINE.state()!=null||ONLINE.busy()){message="Сначала выйди из сетевой партии.";return;}
        cancelBot();cancelLive();cancelAnalysis();arrows.clear();premoveFrom=premoveTo=null;
        game.start(LocalGame.Mode.BOT,ChessEngine.Level.MEDIUM,Side.WHITE,5);game.botName="BlockKnight";
        flipped=false;live=false;switchTo(Tab.PLAY);
    }

    private void playButtons() {
        int y=by+86, w=panelW;
        if(height<260)y=by+74;
        if(!promotion.isEmpty()) {
            y=by+66;
            for(int i=0;i<promotion.size();i++) {
                Move m=promotion.get(i);
                button(promotionName(m),panelX,y+i*21,w,()->{play(m);promotion=List.of();refresh();});
            }
            return;
        }
        int line=height<250?20:22;
        button("Перевернуть",panelX,y,w,()->{flipped=!flipped;selected=null;});
        if(!game.finished()) {
            if(game.mode==LocalGame.Mode.ONLINE){
                button("Сдаться / выйти",panelX,y+line,w,()->{ONLINE.leave();});
                button("Снять премув",panelX,y+line*2,w,()->{premoveFrom=premoveTo=null;selected=null;});
            }else{
                button("Отмена",panelX,y+line,w,()->{cancelBot();cancelLive();game.undo();selected=null;premoveFrom=premoveTo=null;message="";});
                button("Сдаться",panelX,y+line*2,w,()->{cancelBot();game.resign();refresh();});
                if(game.mode==LocalGame.Mode.FRIEND)
                    button("Ничья",panelX,y+line*3,w,()->{game.draw();refresh();});
                else if(y+line*3+20<=height-20)
                    button(live?"Подсказки: ВКЛ":"Подсказки: ВЫКЛ",panelX,y+line*3,w,()->{live=!live;cancelLive();refresh();});
            }
        } else {
            if(!game.history().isEmpty())button("Разобрать",panelX,y+line,w,()->openReview(ReviewGame.local(game)));
            button("PGN",panelX,y+line*2,w,()->{client.keyboard.setClipboard(game.pgn());message="PGN скопирован";});
            if(game.mode==LocalGame.Mode.ONLINE)button("Выйти из сети",panelX,y+line*3,w,ONLINE::leave);
        }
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
        button("Бот: "+BOTS[botIndex]+" • "+nextLevel.label,x,y+24,w,()->{
            botIndex=(botIndex+1)%BOTS.length;
            nextLevel=botIndex<=1?ChessEngine.Level.EASY:botIndex<=4?ChessEngine.Level.MEDIUM:ChessEngine.Level.HARD;refresh();});
        button("Цвет: "+(nextSide==Side.WHITE?"белые":"чёрные"),x,y+48,w,()->{
            nextSide=nextSide==Side.WHITE?Side.BLACK:Side.WHITE;refresh();});
        button("Часы: "+(nextMinutes==0?"без времени":nextMinutes+" мин"),x,y+72,w,()->{
            nextMinutes=switch(nextMinutes){case 0->1;case 1->3;case 3->5;case 5->10;case 10->15;default->0;};refresh();});
        button("Оформление доски",x,y+96,w,()->switchTo(Tab.APPEARANCE));
        button("Начать партию",x,y+124,w,()->{
            if(ONLINE.state()!=null||ONLINE.busy()){message="Сначала выйди из сетевой комнаты.";return;}
            cancelBot();cancelLive();arrows.clear();premoveFrom=premoveTo=null;
            game.start(nextMode,nextLevel,nextSide,nextMinutes);game.botName=BOTS[botIndex];
            flipped=nextMode==LocalGame.Mode.BOT&&nextSide==Side.BLACK;switchTo(Tab.PLAY);});
    }
    private TextFieldWidget field(String label,String val,int x,int y,int w,int max){
        var f=new TextFieldWidget(textRenderer,x,y,w,20,Text.literal(label));
        f.setMaxLength(max);f.setText(val);addDrawableChild(f);return f;
    }
    private void onlineButtons(){
        int w=Math.min(430,width-32),x=(width-w)/2,y=66;
        var state=ONLINE.state();
        if(state!=null){
            if(state.phase().equals("playing"))button("Открыть доску",x,y,w,()->switchTo(Tab.PLAY));
            else button("Ожидание соперника…",x,y,w,()->{});
            button("Покинуть партию",x,y+28,w,()->ONLINE.leave());
            button("Сбросить соединение",x,y+52,w,()->{ONLINE.disconnect();if(game.mode==LocalGame.Mode.ONLINE)game.finish("1/2-1/2","Сессия закрыта");refresh();});
            return;
        }
        if(!BlockKnightClient.PRESENCE.connected()){
            relayField=field("HTTPS-адрес общего сервера BlockKnight",relayDraft,x,y,w,200);
            button("ПОДКЛЮЧИТЬСЯ · ПОКАЗАТЬ ИГРОКОВ",x,y+30,w,()->{
                relayDraft=relayField.getText().trim();
                try{OnlineClient.endpoint(relayDraft);ThemeConfig.setRelayAddress(relayDraft);}
                catch(Exception e){message="Нужен HTTPS (HTTP разрешён только для localhost)";return;}
                BlockKnightClient.PRESENCE.connect(relayDraft,client.getSession().getUsername());
                message="Подключаюсь к игрокам…";
            });
            button("Время дуэли: "+timeName(onlineMinutes),x,y+56,w,()->cycleOnlineTime());
            button("БЫСТРЫЙ ПОДБОР СОПЕРНИКА",x,y+82,w,()->networkStart("queue"));
            message="Один адрес сервера нужен всем друзьям; после подключения появится список игроков.";
            return;
        }
        button("ОТКЛЮЧИТЬСЯ ОТ СПИСКА",x,y,w,()->{BlockKnightClient.PRESENCE.disconnect();refresh();});
        button("Время дуэли: "+timeName(onlineMinutes),x,y+24,w,()->cycleOnlineTime());
        var data=BlockKnightClient.PRESENCE.data();
        int yy=y+54;
        yy+=4;
        if(data!=null&&!data.incoming().isEmpty()){
            for(var invite:data.incoming().stream().limit(2).toList()){
                int rowY=yy;
                button("Принять · "+invite.from(),x,rowY,(w-4)/2,()->{
                    BlockKnightClient.PRESENCE.accept(invite);message="Принимаю вызов…";
                });
                button("Отклонить",x+(w-4)/2+4,rowY,(w-4)/2,()->{
                    BlockKnightClient.PRESENCE.decline(invite);message="Вызов отклонён";
                });
                yy+=23;
            }
        } else { yy+=4; }
        yy+=3;
        if(data!=null&&!data.players().isEmpty()){
            for(var player:data.players().stream().limit(5).toList()){
                int rowY=yy;
                button("⚔ Вызвать · "+player.name(),x,rowY,w,()->{
                    BlockKnightClient.PRESENCE.invite(player,onlineMinutes);message="Отправляю вызов игроку "+player.name()+"…";
                });
                yy+=23;
            }
        } else { yy+=4; }
        if(yy+22<height-28)button("БЫСТРЫЙ ПОДБОР СОПЕРНИКА",x,yy,w,()->networkStart("queue"));
        if(!BlockKnightClient.PRESENCE.error().isBlank())message=BlockKnightClient.PRESENCE.error();
    }
    private void cycleOnlineTime(){
        onlineMinutes=switch(onlineMinutes){case 1->3;case 3->5;case 5->10;case 10->15;default->1;};refresh();
    }
    private String timeName(int min){return min+" мин • "+(min==1?"Bullet":min<=5?"Blitz":"Rapid");}
    private void networkStart(String action){
        if(ONLINE.busy())return;
        if(relayField!=null)relayDraft=relayField.getText().trim();
        if(relayDraft.isBlank())relayDraft=ThemeConfig.relayAddress();
        try{OnlineClient.endpoint(relayDraft);ThemeConfig.setRelayAddress(relayDraft);}
        catch(Exception e){message="Нужен HTTPS (HTTP только localhost)";return;}
        BlockKnightClient.PRESENCE.disconnect();
        cancelBot();cancelLive();cancelAnalysis();live=false;openedOnline=false;onlinePly=-1;onlinePhase="";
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
    private void pollOnline(){
        if(!ONLINE.tick())return;
        var st=ONLINE.state();
        if(st==null){
            if(!ONLINE.error().isBlank())message=ONLINE.error();
            else message="Комната закрыта";
            if(game.mode==LocalGame.Mode.ONLINE&&!game.finished())game.finish("1/2-1/2","Сессия закрыта");
            if(tab==Tab.ONLINE||game.mode==LocalGame.Mode.ONLINE){if(tab==Tab.PLAY)switchTo(Tab.ONLINE);else refresh();}
            return;
        }
        if(!ONLINE.error().isBlank())message=ONLINE.error();
        if(st.phase().equals("waiting")){
            if(!onlinePhase.equals("waiting")){onlinePhase="waiting";if(tab==Tab.ONLINE)refresh();}
            return;
        }
        if(st.phase().equals("playing")){
            boolean changed=onlinePly!=st.moves().size()||!onlinePhase.equals("playing");
            boolean wasFinished=game.finished();
            if(onlinePhase.isEmpty()&&game.mode!=LocalGame.Mode.ONLINE)game.start(LocalGame.Mode.ONLINE,ChessEngine.Level.MEDIUM,Side.valueOf(st.color()),st.minutes());
            game.syncOnline(st);onlinePly=st.moves().size();onlinePhase="playing";
            if(!openedOnline&&tab==Tab.ONLINE){openedOnline=true;flipped=game.human==Side.BLACK;switchTo(Tab.PLAY);}
            else if(tab==Tab.PLAY&&(changed||wasFinished!=game.finished()))refresh();
            tryPremove();
        }
    }
    private void drawOnline(DrawContext c){
        int w=Math.min(430,width-32),x=(width-w)/2;
        var state=ONLINE.state();
        if(state!=null){
            c.fill(x-8,57,x+w+8,Math.min(height-35,142),0xFF202F3D);
            line(c,state.phase().equals("playing")?"ДУЭЛЬ НАЧАЛАСЬ":"ОЖИДАНИЕ СОПЕРНИКА",x,70,ACCENT);
            line(c,state.white()+"  vs  "+state.black(),x,91,WHITE);
            line(c,"Контроль времени: "+timeName(state.minutes()),x,108,MUTED);
            line(c,"Подключение активно · ходы проверяет сервер",x,126,MUTED);
        } else {
            c.fill(x-8,57,x+w+8,Math.min(height-35,103),0xFF202F3D);
            if(BlockKnightClient.PRESENCE.connected()){
                var data=BlockKnightClient.PRESENCE.data();
                int players=data==null?0:data.players().size();
                int incoming=data==null?0:data.incoming().size();
                line(c,"ВЫ В СЕТИ · "+client.getSession().getUsername(),x,68,ACCENT);
                line(c,players+" игроков онлайн · "+incoming+" входящих вызовов",x,86,WHITE);
            } else {
                line(c,"ДУЭЛИ С ДРУЗЬЯМИ",x,68,ACCENT);
                line(c,"Подключитесь к общему серверу, чтобы увидеть игроков.",x,86,MUTED);
                if(!BlockKnightClient.PRESENCE.error().isBlank())line(c,BlockKnightClient.PRESENCE.error(),x,101,0xFFFFB36B);
            }
            line(c,"Вызов приходит как уведомление Minecraft в углу экрана.",x,116,MUTED);
            line(c,"Принять его можно в разделе «Дуэль» → «Входящие вызовы».",x,130,MUTED);
            var data=BlockKnightClient.PRESENCE.data();
            int yy=150;
            if(data!=null&&!data.incoming().isEmpty()){
                line(c,"ВХОДЯЩИЕ ВЫЗОВЫ",x,yy,ACCENT);yy+=14;
                for(var invite:data.incoming().stream().limit(2).toList()){
                    line(c,invite.from()+" · "+timeName(invite.minutes()),x+6,yy,WHITE);yy+=13;
                }
            }
            yy+=4;line(c,"ИГРОКИ В СЕТИ",x,yy,ACCENT);yy+=14;
            if(data!=null&&!data.players().isEmpty()){
                for(var player:data.players().stream().limit(5).toList()){
                    line(c,"● "+player.name(),x+6,yy,WHITE);yy+=13;
                }
            } else line(c,"Никого пока нет — пригласи друзей подключиться.",x+6,yy,MUTED);
            if(!BlockKnightClient.PRESENCE.error().isBlank())line(c,BlockKnightClient.PRESENCE.error(),x,Math.min(height-26,yy+18),0xFFFFB36B);
        }
    }

    private void drawNavigation(DrawContext c) {
        String[] labels={"Главная","Партия","Дуэль","Разбор","Профиль"};
        Tab[] tabs={Tab.HOME,Tab.PLAY,Tab.ONLINE,Tab.REVIEW,Tab.PROFILE};
        int gap=4,navW=Math.max(1,(width-20-gap*4)/5),y=30;
        for(int i=0;i<labels.length;i++){
            int x=10+i*(navW+gap);boolean active=tab==tabs[i];
            c.fill(x,y,x+navW,y+23,active?0xFF3B5366:0xFF263746);
            c.fill(x,y,x+navW,y+1,active?0xFFF0B76E:0xFF344B5D);
            if(active)c.fill(x,y+21,x+navW,y+23,0xFFF0B76E);
            c.drawCenteredTextWithShadow(textRenderer,labels[i],x+navW/2,y+7,active?0xFFFFFFFF:0xFFBAC8D3);
        }
    }
    private void homeCard(DrawContext c,int x,int y,int w,int h,int accent,String title,String subtitle,boolean primary){
        c.fill(x,y,x+w,y+h,primary?0xFF304858:0xFF223342);
        c.fill(x,y,x+4,y+h,accent);
        c.fill(x+4,y+h-1,x+w,y+h,0xFF40586A);
        c.drawTextWithShadow(textRenderer,title,x+13,y+4,0xFFF4F6F8);
        if(subtitle!=null&&!subtitle.isBlank())c.drawTextWithShadow(textRenderer,trim(subtitle,w-24),x+13,y+16,0xFFB9C7D2);
    }
    private boolean inside(double mx,double my,int x,int y,int w,int h){return mx>=x&&mx<x+w&&my>=y&&my<y+h;}
    private boolean homeActionAt(double mx,double my){
        int contentW=Math.min(760,width-32),x=(width-contentW)/2;
        if(width>=560&&height>=330){
            int boardSize=Math.min(236,Math.min(height-190,(contentW-28)/2));
            int rx=x+boardSize+28,rw=contentW-boardSize-28;
            if(inside(mx,my,rx,106,rw,32)){startQuickGame();return true;}
            if(inside(mx,my,rx,145,rw,32)){switchTo(Tab.ONLINE);return true;}
            int half=(rw-8)/2;
            if(inside(mx,my,rx,184,half,26)){switchTo(Tab.SETUP);return true;}
            if(inside(mx,my,rx+half+8,184,rw-half-8,26)){switchTo(Tab.REVIEW);return true;}
            if(inside(mx,my,rx,216,half,26)){switchTo(Tab.PROFILE);return true;}
            if(inside(mx,my,rx+half+8,216,rw-half-8,26)){switchTo(Tab.ENGINE);return true;}
            if(inside(mx,my,rx,248,rw,26)){switchTo(Tab.APPEARANCE);return true;}
            if(game.history().size()>0&&!game.finished()&&inside(mx,my,rx,280,rw,26)){switchTo(Tab.PLAY);return true;}
        }else{
            int w=Math.min(500,width-32),x0=(width-w)/2,gap=8,half=(w-gap)/2,y=102;
            if(inside(mx,my,x0,y,half,28)){startQuickGame();return true;}
            if(inside(mx,my,x0+half+gap,y,half,28)){switchTo(Tab.SETUP);return true;}
            if(inside(mx,my,x0,y+34,w,28)){switchTo(Tab.ONLINE);return true;}
            if(inside(mx,my,x0,y+68,half,28)){switchTo(Tab.REVIEW);return true;}
            if(inside(mx,my,x0+half+gap,y+68,half,28)){switchTo(Tab.PROFILE);return true;}
            if(inside(mx,my,x0,y+102,half,28)){switchTo(Tab.ENGINE);return true;}
            if(inside(mx,my,x0+half+gap,y+102,half,28)){switchTo(Tab.APPEARANCE);return true;}
        }
        return false;
    }
    private void drawHome(DrawContext c){
        int contentW=Math.min(760,width-32),x=(width-contentW)/2;
        c.fill(x,57,x+contentW,88,0xFF233545);
        c.fill(x,57,x+4,88,ACCENT);
        c.drawTextWithShadow(textRenderer,"ШАХМАТЫ ВНУТРИ MINECRAFT",x+14,65,WHITE);
        c.drawTextWithShadow(textRenderer,"Играй, анализируй и вызывай друзей на дуэль",x+14,75,MUTED);
        if(width>=560&&height>=330){
            int boardSize=Math.min(236,Math.min(height-190,(contentW-28)/2));
            int oldX=bx,oldY=by,oldCell=cell;
            bx=x;by=103;cell=Math.max(8,boardSize/8);
            c.fill(bx-5,by-5,bx+cell*8+5,by+cell*8+5,0xFF0C151E);
            drawBoard(c,previewBoard,false,null,null,Set.of());
            bx=oldX;by=oldY;cell=oldCell;
            int rx=x+boardSize+28,rw=contentW-boardSize-28;
            c.fill(rx-8,98,rx+rw+8,Math.max(280,height-32),0xFF1C2B38);
            c.fill(rx-8,98,rx-5,Math.max(280,height-32),0xFF86C85A);
            homeCard(c,rx,106,rw,32,0xFF86C85A,"БЫСТРАЯ ИГРА · 5 МИН","Против BlockKnight",true);
            homeCard(c,rx,145,rw,32,0xFFF0B76E,"ДУЭЛЬ С ИГРОКОМ","Вызови друга в один клик",true);
            int half=(rw-8)/2;
            homeCard(c,rx,184,half,26,0xFF779FC5,"НОВАЯ ПАРТИЯ","",false);
            homeCard(c,rx+half+8,184,rw-half-8,26,0xFFCDA17D,"РАЗБОР","",false);
            homeCard(c,rx,216,half,26,0xFF91AA84,"ПРОФИЛЬ","",false);
            homeCard(c,rx+half+8,216,rw-half-8,26,0xFF9B88BD,"ДВИЖОК","",false);
            homeCard(c,rx,248,rw,26,0xFF779FC5,"ОФОРМЛЕНИЕ ДОСКИ И ФИГУР","",false);
            if(game.history().size()>0&&!game.finished())homeCard(c,rx,280,rw,26,0xFFFFB36B,"ПРОДОЛЖИТЬ ТЕКУЩУЮ ПАРТИЮ","",false);
            if(height>360){
                if(BlockKnightClient.PRESENCE.connected()){
                    var data=BlockKnightClient.PRESENCE.data();int count=data==null?0:data.players().size();
                    line(c,"● В СЕТИ · "+count+" игроков",rx,318,0xFF86C85A);
                }else line(c,"Подключи общий сервер друзей во вкладке «Дуэль»",rx,318,MUTED);
            }
        }else{
            int w=Math.min(500,width-32),x0=(width-w)/2,gap=8,half=(w-gap)/2,y=102;
            homeCard(c,x0,y,half,28,0xFF86C85A,"БЫСТРАЯ ИГРА","",true);
            homeCard(c,x0+half+gap,y,half,28,0xFFF0B76E,"НОВАЯ ПАРТИЯ","",false);
            homeCard(c,x0,y+34,w,28,0xFFF0B76E,"ДУЭЛЬ С ИГРОКОМ","",true);
            homeCard(c,x0,y+68,half,28,0xFFCDA17D,"РАЗБОР","",false);
            homeCard(c,x0+half+gap,y+68,half,28,0xFF91AA84,"ПРОФИЛЬ","",false);
            homeCard(c,x0,y+102,half,28,0xFF9B88BD,"ДВИЖОК","",false);
            homeCard(c,x0+half+gap,y+102,half,28,0xFF779FC5,"ВИД","",false);
            line(c,BlockKnightClient.PRESENCE.connected()?"СЕТЬ ПОДКЛЮЧЕНА":"Сеть друзей настраивается во вкладке «Дуэль»",x,245,MUTED);
        }
    }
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
        int half=(panelW-4)/2, y=by+66;
        button("<",panelX,y,half,()->navigateReview(-1));
        button(">",panelX+half+4,y,half,()->navigateReview(1));
        button("Этот ход",panelX,y+22,panelW,()->runReview(false));
        button(analysis!=null&&!analysis.isDone()?"Остановить":"Вся партия",panelX,y+44,panelW,()->{
            if(analysis!=null&&!analysis.isDone()) {cancelAnalysis();refresh();} else runReview(true);
        });
        button(switch(reviewView){case 0->"Почему ход?";case 1->"Статистика";case 2->ThemeConfig.bestArrow()?"Лучший ход":"К доске";default->"К доске";},panelX,y+66,panelW,()->{reviewView=(reviewView+1)%(ThemeConfig.bestArrow()?4:3);refresh();});
        if(y+108<=height-18)button("История / PGN",panelX,y+88,panelW,()->{cancelAnalysis();review=null;reviewView=0;refresh();});
        else button("PGN / история",bx,height-38,Math.max(60,cell*8),()->{cancelAnalysis();review=null;reviewView=0;refresh();});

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
            if(game.finished())refresh();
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
        c.fill(8,8,width-8,height-8,PANEL);
        c.drawCenteredTextWithShadow(textRenderer,"BLOCKKNIGHT",width/2,15,WHITE);
        drawNavigation(c);
        if(tab==Tab.HOME) drawHome(c);
        else if(tab==Tab.PLAY) drawPlay(c);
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
    private void drawPlay(DrawContext c) {
        var hist=game.history(); Move last=hist.isEmpty()?null:hist.getLast().move();
        Set<Square> legal=new HashSet<>();
        if(selected!=null&&game.humanTurn())for(Move m:game.board.legalMoves())if(m.getFrom()==selected)legal.add(m.getTo());
        drawBoard(c,game.board,flipped,last,selected,legal);
        var st=ONLINE.state();
        String mode=game.mode==LocalGame.Mode.BOT?game.botName:game.mode==LocalGame.Mode.ONLINE&&st!=null?(game.human==Side.WHITE?st.black():st.white()):"Два игрока";
        drawHead(c,mode,panelX,by,14,false);
        line(c,mode,panelX+18,by+3,WHITE);
        String mine=client.getSession().getUsername();
        if(client.player!=null)PlayerSkinDrawer.draw(c,client.player.getSkin(),panelX,by+17,14);
        else drawHead(c,mine,panelX,by+17,14,true);
        line(c,mine,panelX+18,by+19,WHITE);
        line(c,"Б "+clock(Side.WHITE)+"  Ч "+clock(Side.BLACK),panelX,by+34,MUTED);
        String status=game.finished()?game.reason()+" "+game.result():game.botTurn()?"Бот думает…":game.board.isKingAttacked()?"Шах!":"Ход "+(game.board.getSideToMove()==Side.WHITE?"белых":"чёрных");
        line(c,status,panelX,by+47,ACCENT);
        line(c,premoveTo!=null?"Премув: "+premoveFrom+"-"+premoveTo:"Ходов: "+hist.size(),panelX,by+60,MUTED);
        if(live&&game.mode==LocalGame.Mode.BOT&&liveResult!=null){
            var r=liveResult;
            line(c,r.category().badge+" "+r.label()+" d"+r.depth(),panelX,by+73,r.category().color);
            if(ThemeConfig.badge()&&liveCompletedIndex>=0&&liveCompletedIndex<hist.size()&&hist.size()-liveCompletedIndex<=2)
                moveBadge(c,hist.get(liveCompletedIndex).move().getTo(),flipped,r.category());
            if(ThemeConfig.evalBar())drawEvalBar(c,game.human==Side.WHITE?r.score():-r.score(),flipped);
        }
        if(live&&game.mode==LocalGame.Mode.BOT&&liveResult!=null&&height>280)
            c.drawWrappedTextWithShadow(textRenderer,Text.literal(explain(liveResult)),panelX,by+180,panelW,MUTED);
    }
    private void drawHead(DrawContext c,String name,int x,int y,int n,boolean self){
        int u=Math.max(1,n/8),h=name.hashCode(),hair=0xFF000000|(h&0x007F7F7F)|0x00303030;
        c.fill(x,y,x+n,y+n,0xFFAE8061);
        c.fill(x,y,x+n,y+u*2,hair);c.fill(x,y,x+u,y+n,hair);c.fill(x+n-u,y,x+n,y+n,hair);
        c.fill(x+u*2,y+u*4,x+u*3,y+u*5,0xFFF1F5F8);c.fill(x+n-u*3,y+u*4,x+n-u*2,y+u*5,0xFFF1F5F8);
        c.fill(x+u*3,y+n-u*2,x+n-u*3,y+n-u,0xFF573D35);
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
        line(c,"@"+profile.username()+"  "+profile.title(),16,100,WHITE);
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
            if(height>295)c.drawWrappedTextWithShadow(textRenderer,Text.literal(explain(r)),panelX,by+180,panelW,MUTED);
        }else{
            line(c,"Оценка: не рассчитана",panelX,by+14,MUTED);
            line(c,"Готово: "+reviews.size()+"/"+review.moves().size(),panelX,by+28,ACCENT);
        }
        if(!analysisError.isBlank())line(c,"Ошибка анализа",panelX,by+53,0xFFFF8C8C);
        if(by+cell*8+14<height-18)line(c,"Оценка BlockKnight (приблизительная)",bx,by+cell*8+5,MUTED);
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
            if(tab==Tab.PLAY&&(s==premoveFrom||s==premoveTo))c.fill(x,y,x+cell,y+cell,0x99E26464);
            if(s==selection)c.fill(x,y,x+cell,y+cell,BoardAppearance.alpha(theme.highlight(),175));
            if(checked==s)c.fill(x,y,x+cell,y+cell,0x99EF5959);
            PieceArt.draw(c,board.getPiece(s),x,y,cell,theme.style(),theme.scale());
            if(theme.legalDots()&&legal.contains(s)){
                int d=Math.max(2,cell/7), cx=x+cell/2,cy=y+cell/2;
                c.fill(cx-d,cy-d,cx+d,cy+d,BoardAppearance.alpha(theme.highlight(),205));
            }
        }
        if(tab==Tab.PLAY||tab==Tab.REVIEW)for(Arrow a:arrows)drawArrow(c,a,flip);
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
        if(premoveFrom==null||premoveTo==null||!game.humanTurn()||game.mode==LocalGame.Mode.FRIEND||game.mode==LocalGame.Mode.ONLINE&&ONLINE.busy())return;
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
        if(click.button()==0&&click.y()>=30&&click.y()<53){
            int gap=4,navW=Math.max(1,(width-20-gap*4)/5),dx=(int)click.x()-10;
            if(dx>=0&&dx<5*(navW+gap)){
                int index=dx/(navW+gap);
                if(index<5&&dx%(navW+gap)<navW){
                    Tab[] tabs={Tab.HOME,Tab.PLAY,Tab.ONLINE,Tab.REVIEW,Tab.PROFILE};
                    switchTo(tabs[index]);return true;
                }
            }
        }
        if(tab==Tab.HOME&&click.button()==0&&homeActionAt(click.x(),click.y()))return true;
        if(click.button()==0) arrows.clear();
        Square target=target(click,tab==Tab.PLAY&&flipped);
        if((tab==Tab.PLAY||tab==Tab.REVIEW)&&click.button()==1&&target!=null){rightStart=target;return true;}
        if(tab==Tab.PLAY&&click.button()==0&&target!=null&&promotion.isEmpty()){
            arrows.clear();
            if(game.finished())return true;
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
            Square end=target(click,tab==Tab.PLAY&&flipped);
            if(end!=null){Arrow a=new Arrow(rightStart,end);if(!arrows.remove(a)&&arrows.size()<32)arrows.add(a);}
            rightStart=null;return true;
        }
        return super.mouseReleased(click);
    }
    private void play(Move move){
        if(game.mode==LocalGame.Mode.ONLINE)ONLINE.move(move.toString(),game.history().size());
        else game.play(move);
        selected=null;if(game.finished())refresh();
    }
    private static String safeError(Throwable e){
        if(e instanceof ExecutionException&&e.getCause()!=null)e=e.getCause();
        String s=e.getMessage();return s==null?e.getClass().getSimpleName():s;
    }
    public static void onDuelAccepted(Wire.State acceptedState) {
        if(acceptedState==null)return;
        MinecraftClient mc=MinecraftClient.getInstance();
        ONLINE.adopt(ThemeConfig.relayAddress(),acceptedState);
        BlockKnightClient.PRESENCE.disconnect();
        LocalGame game=BlockKnightClient.GAME;
        game.syncOnline(acceptedState);
        Screen previous=mc.currentScreen;
        mc.setScreen(new ChessHubScreen(previous,game));
    }
    @Override public void close(){game.stopClock();cancelBot();cancelLive();cancelAnalysis();if(profileTask!=null)profileTask.cancel(true);MinecraftClient.getInstance().setScreen(parent);}
    @Override public void removed(){game.stopClock();cancelBot();cancelLive();cancelAnalysis();if(profileTask!=null)profileTask.cancel(true);}
}
