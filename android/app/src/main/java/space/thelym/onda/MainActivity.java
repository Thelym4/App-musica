package space.thelym.onda;

import android.app.AlertDialog;
import android.content.*;
import android.content.res.ColorStateList;
import android.graphics.*;
import android.os.*;
import android.text.*;
import android.view.*;
import android.view.inputmethod.*;
import android.widget.*;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.media3.common.Player;
import androidx.media3.common.util.UnstableApi;

import org.json.*;
import java.util.*;
import java.util.function.Consumer;
import okhttp3.Call;
import static space.thelym.onda.OndaApi.*;

@UnstableApi
public class MainActivity extends Design implements PlaybackService.Observer {
    private final Handler ui=new Handler(Looper.getMainLooper());
    private final Deque<Page> history=new ArrayDeque<>();
    private LinearLayout root, body, mini, header;
    private Backdrop backdrop;
    private ListView list;
    private EditText search;
    private OndaApi api;
    private PlaybackService music;
    private Call request;
    private boolean bound, connected, resumed;
    private String shared="", query="";
    private Page page=new Page("home","Inicio");
    private int generation;
    private List<JSONObject> displayed=new ArrayList<>();
    private List<Lyrics> lyrics=Collections.emptyList();
    private final List<TextView> lyricViews=new ArrayList<>();
    private int activeLine=-1;
    private JSONObject shown;
    private Icon toggle, heart, shuffle, repeat;
    private TextView elapsed, remaining, one;
    private SeekBar seek;
    private ProgressBar miniProgress;
    private RhythmView rhythm;
    private boolean dragging;

    static final class Page {
        final String path, title;
        int scroll;
        Page(String path,String title) { this.path=path; this.title=title; }
    }

    private final ServiceConnection binding=new ServiceConnection() {
        public void onServiceConnected(ComponentName name,IBinder binder) {
            music=PlaybackService.get();
            if (music==null) return;
            music.observer=MainActivity.this;
            if (music.api!=null) {
                api=music.api;
                connected=true;
                render();
                receive();
            } else {
                String saved=getSharedPreferences("onda",0).getString("server",null);
                if (saved==null) login(BuildConfig.DEFAULT_SERVER,"");
                else connect(saved,"");
            }
        }
        public void onServiceDisconnected(ComponentName name) {
            connected=false;
            music=null;
            root.removeAllViews();
            root.addView(heading("Reconectando…"));
        }
    };

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        WindowCompat.setDecorFitsSystemWindows(getWindow(),false);
        accent=getSharedPreferences("onda",0).getInt("accent",MINT);
        root=box(false);
        FrameLayout screen=new FrameLayout(this);
        backdrop=new Backdrop(this,getSharedPreferences("onda",0).getInt("scene",0));
        screen.addView(backdrop,FILL,FILL);
        screen.addView(root,FILL,FILL);
        setContentView(screen);
        ViewCompat.setOnApplyWindowInsetsListener(root,(view,insets)->{
            androidx.core.graphics.Insets edges=insets.getInsets(WindowInsetsCompat.Type.systemBars() |
                WindowInsetsCompat.Type.displayCutout() | WindowInsetsCompat.Type.ime());
            view.setPadding(edges.left,edges.top,edges.right,edges.bottom);
            return insets;
        });
        if (state!=null) {
            page=new Page(state.getString("page","home"),state.getString("caption","Inicio"));
            query=state.getString("q","");
            shared=state.getString("share","");
        } else takeIntent(getIntent());
        bound=bindService(new Intent(this,PlaybackService.class),binding,BIND_AUTO_CREATE);
        root.addView(heading("Conectando…"));
    }

    @Override public void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putString("page",page.path);
        out.putString("caption",page.title);
        out.putString("q",query);
        out.putString("share",shared);
    }

    @Override public void onNewIntent(Intent i) { super.onNewIntent(i); takeIntent(i); receive(); }
    private void takeIntent(Intent i) {
        if (Intent.ACTION_SEND.equals(i.getAction()) && i.getStringExtra(Intent.EXTRA_TEXT)!=null)
            shared=i.getStringExtra(Intent.EXTRA_TEXT).trim();
    }
    private void receive() {
        if (!connected || shared.isEmpty()) return;
        String link=shared;
        shared="";
        java.util.regex.Matcher m=java.util.regex.Pattern.compile("https?://\\S+").matcher(link);
        download(m.find()?m.group():link);
    }
    @Override public void onStart() { super.onStart(); resumed=true; ui.post(pulse);
        if (connected && page.path.equals("downloads")) load(); }
    @Override public void onStop() { resumed=false; ui.removeCallbacks(pulse); super.onStop(); }
    @Override public void onDestroy() {
        cancel();
        ui.removeCallbacksAndMessages(null);
        if (music!=null && music.observer==this) music.observer=null;
        if (bound) unbindService(binding);
        super.onDestroy();
    }
    private void cancel() {
        generation++;
        if (request!=null) request.cancel();
        ui.removeCallbacks(reloadJobs);
        ui.removeCallbacks(searchNow);
    }
    @Override public void failed(String reason) { Toast.makeText(this,reason,Toast.LENGTH_SHORT).show(); }
    private void login(String address,String message) {
        cancel();
        connected=false;
        root.removeAllViews();
        ScrollView scroll=new ScrollView(this);
        LinearLayout form=box(false);
        scroll.addView(form);
        root.addView(scroll,lp(FILL,FILL));
        form.addView(space(36));
        FrameLayout hero=banner(162);
        TextView logo=label("Onda",42,PAPER,true);
        pad(logo,24,18);
        hero.addView(logo, FILL, WRAP);
        form.addView(hero);
        form.addView(heading("Conecta con tu música"));
        LinearLayout fields=box(false);
        pad(fields,20,6);
        form.addView(fields);
        EditText url=input("https://…",address), pass=input("Contraseña si la necesitas","");
        url.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_URI);
        pass.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD);
        fields.addView(url);
        fields.addView(space(12));
        fields.addView(pass);
        fields.addView(space(18));
        fields.addView(pill("Conectar",true,()->connect(url.getText().toString(),pass.getText().toString())),lp(FILL,dp(52)));
        TextView note=label(message.isEmpty()?"Usa HTTPS o la IP de tu red local, por ejemplo http://192.168.1.50:8800":message,14,message.isEmpty()?SOFT:PINK,false);
        note.setSingleLine(false);
        pad(note,0,16);
        fields.addView(note);
    }

    private void connect(String address,String pass) {
        try { api=new OndaApi(this,address); }
        catch (Exception e) { login(address,"Comprueba la dirección del servidor."); return; }
        cancel();
        root.removeAllViews();
        root.addView(heading("Conectando…"));
        int ticket=generation;
        boolean auth=!pass.isEmpty();
        request=api.request(auth?"POST":"GET",auth?"auth/login":"auth/me",body("password",pass),data->{
            if (ticket!=generation || music==null) return;
            if (!(data instanceof JSONObject) || !((JSONObject)data).optBoolean(auth?"ok":"authenticated")) {
                login(address,"Introduce tu contraseña de Onda.");
                return;
            }
            api.remember();
            music.connect(api);
            connected=true;
            render();
            receive();
        },(code,msg)->{ if (ticket==generation) login(address,msg); });
    }

    private void signOut() {
        connected=false;
        history.clear();
        page=new Page("home","Inicio");
        query="";
        music.reset();
        stopService(new Intent(this,PlaybackService.class));
        api.forget();
        login(api.base,"");
    }

    private void mutate(String method,String path,JSONObject fields,Consumer<JSONObject> done) {
        OndaApi source=api;
        api.request(method,path,fields,value->{
            if (source==api && connected && !isDestroyed() && value instanceof JSONObject) done.accept((JSONObject)value);
        },(code,msg)->{
            if (source!=api || isDestroyed() || !connected) return;
            if (code==401) signOut(); else failed(msg);
        });
    }

    private void go(String path,String title) {
        if (list!=null) page.scroll=list.getFirstVisiblePosition();
        if (!page.path.equals(path)) history.push(page);
        page=new Page(path,title);
        render();
    }

    private void tab(String path,String title) { history.clear(); page=new Page(path,title); render(); }

    @Override public void onBackPressed() {
        if (!connected) { moveTaskToBack(true); return; }
        if (!history.isEmpty()) { page=history.pop(); render(); }
        else if (!page.path.equals("home")) tab("home","Inicio");
        else moveTaskToBack(true);
    }

    private void nav(LinearLayout bar,String path,String title,String glyph,boolean active) {
        LinearLayout item=box(false);
        item.setGravity(Gravity.CENTER_HORIZONTAL);
        int color=active?accent:SOFT;
        Icon i=icon(glyph,title,color,()->tab(path,title));
        item.addView(i,lp(dp(44),dp(40)));
        item.addView(label(title,11,color,true));
        surface(item,CLEAR,16,()->tab(path,title));
        bar.addView(item,new LinearLayout.LayoutParams(0,FILL,1));
    }

    private void render() {
        if (!connected || isDestroyed()) return;
        cancel();
        root.removeAllViews();
        resetControls();
        String path=page.path;
        if ((path.equals("now") || path.equals("lyrics")) && music.current()==null) {
            tab("home","Inicio"); return;
        }
        boolean full=path.equals("now");
        LinearLayout top=box(true);
        pad(top,6,0);
        if (!history.isEmpty() || full) top.addView(icon(BACK,"Volver",PAPER,this::onBackPressed));
        else {
            ImageView logo=new ImageView(this);
            logo.setImageResource(R.drawable.ic_logo);
            pad(logo,5,5);
            top.addView(logo,lp(dp(46),dp(46)));
        }
        top.addView(label(path.equals("home")?"Onda":page.title,full?17:23,PAPER,true),grow());
        top.addView(icon(full?MOON:PREFS,full?"Temporizador":"Ajustes",SOFT,
            ()->{ if (full) sleepMenu(); else go("settings","Ajustes"); }));
        root.addView(top,lp(FILL,dp(60)));
        body=box(false);
        root.addView(body,new LinearLayout.LayoutParams(FILL,0,1));
        list=null;
        if (full) { now(); return; }
        if (path.equals("search")) {
            search=input("Canciones, álbumes, artistas o letras",query);
            search.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
            LinearLayout.LayoutParams p=lp(FILL,dp(54));
            p.setMargins(dp(18),dp(4),dp(18),dp(10));
            body.addView(search,p);
            search.setSelection(query.length());
            search.setOnEditorActionListener((v,action,event)->{
                if (action!=EditorInfo.IME_ACTION_SEARCH || query.trim().isEmpty()) return false;
                download(query.trim());
                return true;
            });
            search.addTextChangedListener(new TextWatcher() {
                public void beforeTextChanged(CharSequence s,int a,int b,int c) {}
                public void onTextChanged(CharSequence s,int a,int b,int c) {}
                public void afterTextChanged(Editable s) {
                    query=s.toString();
                    page.scroll=0;
                    cancel();
                    ui.postDelayed(searchNow,320);
                }
            });
        }
        list=new ListView(this);
        list.setSelector(new android.graphics.drawable.ColorDrawable(CLEAR));
        list.setDivider(null);
        list.setVerticalScrollBarEnabled(false);
        header=box(false);
        list.addHeaderView(header,null,false);
        body.addView(list,lp(FILL,FILL));
        mini=box(false);
        root.addView(mini);
        LinearLayout bar=box(true);
        pad(bar,6,2);
        nav(bar,"home","Inicio",HOME,path.equals("home"));
        nav(bar,"search","Buscar",SEARCH,path.equals("search"));
        nav(bar,"tracks","Biblioteca",LIBRARY,path.startsWith("track")||path.startsWith("album")||path.startsWith("artist")||path.startsWith("playlist")||path.startsWith("smart"));
        nav(bar,"downloads","Descargas",DOWN,path.equals("downloads"));
        root.addView(bar,lp(FILL,dp(66)));
        miniPlayer();
        load();
    }

    private final Runnable searchNow=this::load;
    private final Runnable reloadJobs=()->{ if (resumed && connected && page.path.equals("downloads")) load(); };

    private void load() {
        if (list==null || !connected || isDestroyed()) return;
        cancel();
        int ticket=generation;
        String path=page.path;
        if (path.equals("queue") || path.equals("settings") || (path.equals("search") && query.trim().isEmpty())) {
            show(new JSONObject()); return;
        }
        if (path.equals("search")) path="search?q="+android.net.Uri.encode(query.trim());
        if (path.equals("lyrics")) path="tracks/"+field(music.current(),"id")+"/lyrics";
        if (list.getAdapter()==null) {
            if (path.startsWith("versions?")) note("Buscando versiones disponibles…");
            header.addView(new ProgressBar(this),lp(FILL,dp(56)));
            list.setAdapter(new ArrayAdapter<String>(this,android.R.layout.simple_list_item_1));
        }
        request=api.request("GET",path,null,data->{ if (ticket==generation && connected) show(data); },
            (code,msg)->{
                if (ticket!=generation || !connected) return;
                if (code==401) { signOut(); return; }
                header.removeAllViews();
                note(msg);
                actions(pill("Reintentar",true,this::load),pill("Servidor",false,this::signOut));
                list.setAdapter(new ArrayAdapter<String>(this,android.R.layout.simple_list_item_1));
            });
    }

    private static ArrayList<JSONObject> rows(JSONArray a) {
        ArrayList<JSONObject> items=new ArrayList<>();
        if (a!=null) for (int i=0;i<a.length();i++) if (a.optJSONObject(i)!=null) items.add(a.optJSONObject(i));
        return items;
    }
    private void note(String value) {
        TextView t=label(value,15,SOFT,false);
        t.setSingleLine(false);
        pad(t,20,12);
        header.addView(t);
    }
    private void actions(View... views) {
        HorizontalScrollView scroll=new HorizontalScrollView(this);
        scroll.setHorizontalScrollBarEnabled(false);
        LinearLayout row=box(true);
        pad(row,18,6);
        for (View v:views) { row.addView(v); row.addView(space(8)); }
        scroll.addView(row);
        header.addView(scroll);
    }
    private TextView link(String text,String path) {
        return pill(text,page.path.equals(path),()->go(path,text));
    }
    private void categories() {
        actions(link("Canciones","tracks"),link("Álbumes","albums"),link("Artistas","artists"),link("Listas","playlists"));
    }
    private void smart() {
        actions(link("Favoritas","smart/liked"),link("Historial","smart/history"),link("Más escuchadas","smart/most-played"),
            link("Nuevas","smart/recent"),link("Sin escuchar","smart/unplayed"),link("Olvidadas","smart/forgotten"));
    }
    private void hero(String eyebrow,String title,String subtitle,JSONObject track,Runnable run) {
        FrameLayout hero=banner(172);
        LinearLayout row=box(true);
        pad(row,18,12);
        LinearLayout info=box(false);
        TextView small=label(eyebrow,11,accent,true);
        small.setLetterSpacing(.13f);
        info.addView(small);
        info.addView(space(9));
        info.addView(label(title,23,PAPER,true));
        info.addView(space(5));
        info.addView(label(subtitle,14,0xFFE1DFF8,false));
        info.addView(space(15));
        info.addView(pill(track==null?"Añadir música":"Reproducir",true,run),lp(WRAP,dp(42)));
        row.addView(info,grow());
        if (track!=null) {
            row.addView(space(8));
            ImageView image=cover(api,track,106,false);
            image.setElevation(dp(8));
            row.addView(image);
        }
        hero.addView(row,FILL,FILL);
        hero.setOnClickListener(v->run.run());
        header.addView(hero);
    }
    private void shelf(String title,List<JSONObject> items,String type) {
        if (items.isEmpty()) return;
        header.addView(heading(title));
        HorizontalScrollView scroll=new HorizontalScrollView(this);
        scroll.setHorizontalScrollBarEnabled(false);
        LinearLayout row=box(true);
        pad(row,18,0);
        for (int i=0;i<Math.min(items.size(),16);i++) {
            JSONObject t=items.get(i);
            final int index=i;
            LinearLayout tile=box(false);
            ImageView art=cover(api,t,124,true);
            if (type.equals("artists")) art.setBackground(shape(PANEL,64));
            tile.addView(art);
            tile.addView(space(9));
            tile.addView(label(field(t,type.isEmpty()?"title":"name"),14,PAPER,true));
            tile.addView(space(3));
            tile.addView(label(field(t,"artist"),12,SOFT,false));
            surface(tile,CLEAR,16,()->{
                if (type.isEmpty()) music.play(items,index); else open(type,t);
            });
            row.addView(tile,lp(dp(124),WRAP));
            row.addView(space(14));
        }
        scroll.addView(row);
        header.addView(scroll);
    }
    private void open(String type,JSONObject t) {
        String name=field(t,"name"), encoded=android.net.Uri.encode(name);
        if (type.equals("playlists")) go("playlists/"+field(t,"id"),name);
        else if (type.equals("albums")) go("album?name="+encoded+"&artist="+android.net.Uri.encode(field(t,"artist")),name);
        else go("artist?name="+encoded,name);
    }
    private void show(Object value) {
        String path=page.path;
        int offset=path.equals("downloads")?list.getFirstVisiblePosition():page.scroll;
        header.removeAllViews();
        JSONObject obj=value instanceof JSONObject?(JSONObject)value:new JSONObject();
        displayed=rows(value instanceof JSONArray?(JSONArray)value:obj.optJSONArray("tracks"));
        String type="";
        if (path.equals("home")) {
            List<JSONObject> recent=rows(obj.optJSONArray("recent_played"));
            displayed=rows(obj.optJSONArray("recent_added"));
            List<JSONObject> feature=recent.isEmpty()?displayed:recent;
            if (feature.isEmpty()) {
                hero("TU BIBLIOTECA","Todo empieza aquí","Añade tu primera canción",null,this::addMusic);
            } else {
                JSONObject t=feature.get(0);
                hero(recent.isEmpty()?"RECIÉN AÑADIDA":"VUELVE A ESCUCHAR",field(t,"title"),field(t,"artist"),t,()->music.play(feature,0));
            }
            smart();
            shelf("Tus álbumes",rows(obj.optJSONArray("albums")),"albums");
            shelf("En bucle",rows(obj.optJSONArray("top")),"");
            shelf("Tus listas",rows(obj.optJSONArray("playlists")),"playlists");
            if (!displayed.isEmpty()) header.addView(heading("Últimas incorporaciones"));
        } else if (path.startsWith("versions?")) {
            type="version";
            displayed=rows(obj.optJSONArray("items"));
            android.net.Uri uri=android.net.Uri.parse("https://onda.invalid/"+path);
            String term=uri.getQueryParameter("q"), filter=uri.getQueryParameter("source");
            int number=obj.optInt("page",1);
            header.addView(heading(term));
            List<View> sources=new ArrayList<>();
            sources.add(pill("Todas",TextUtils.isEmpty(filter),()->versions(term,"",1)));
            JSONArray providers=obj.optJSONArray("sources");
            if (providers!=null) for (int n=0;n<providers.length();n++) {
                String provider=providers.optString(n);
                sources.add(pill(provider,provider.equals(filter),()->versions(term,provider,1)));
            }
            actions(sources.toArray(new View[0]));
            JSONArray errors=obj.optJSONArray("errors");
            if (errors!=null && errors.length()>0) {
                List<String> failed=new ArrayList<>();
                for (int n=0;n<errors.length();n++) failed.add(errors.optString(n));
                note("Sin respuesta de "+TextUtils.join(", ",failed)+". Prueba de nuevo.");
            }
            List<View> links=new ArrayList<>();
            if (number>1) links.add(pill("Anterior",false,()->versions(term,filter,number-1)));
            if (obj.optBoolean("more")) links.add(pill("Más versiones",false,()->versions(term,filter,number+1)));
            links.add(pill("Nueva búsqueda",false,this::addMusic));
            actions(links.toArray(new View[0]));
            note(displayed.isEmpty()?"Sin resultados en esta página.":"Página "+number+"  ·  Toca una versión para elegirla");
        } else if (path.equals("search")) {
            if (query.trim().isEmpty()) { header.addView(heading("Explora tu música")); smart(); categories(); }
            else {
                String term=query.trim();
                actions(pill(direct(term)?"Añadir enlace":"Buscar versiones en internet",true,()->download(term)));
                shelf("Artistas",rows(obj.optJSONArray("artists")),"artists");
                shelf("Álbumes",rows(obj.optJSONArray("albums")),"albums");
                shelf("Listas",rows(obj.optJSONArray("playlists")),"playlists");
                shelf("En la letra",rows(obj.optJSONArray("lyrics")),"");
                if (!displayed.isEmpty()) header.addView(heading("Canciones"));
                else if (header.getChildCount()==0) note("No hay resultados para «"+query+"».");
            }
        } else if (path.equals("settings")) {
            header.addView(heading("Reproductor"));
            actions(pill("Visualizador · "+RhythmView.STYLES[visualStyle()],false,this::visualMenu));
            header.addView(heading("Ambiente"));
            actions(scene("Aurora",0),scene("Horizonte",1),scene("Órbita",2),scene("OLED",3));
            header.addView(heading("Color de los controles"));
            actions(color("Menta",MINT),color("Lavanda",LILAC),color("Rosa",PINK));
            header.addView(heading("Tu música"));
            actions(link("Tu Onda","stats"),pill("Temporizador",false,this::sleepMenu));
            header.addView(heading("Servidor"));
            note(api.base);
            actions(pill("Escanear música",false,()->mutate("POST","library/scan",null,result->failed("Escaneo completado"))),
                pill("Cambiar o salir",false,this::signOut));
        } else if (path.equals("stats")) {
            header.addView(heading("Últimos 30 días"));
            note((int)obj.optDouble("listened_seconds",0)/60+" min de música  ·  "+obj.optInt("plays")+" reproducciones");
            shelf("Artistas favoritos",rows(obj.optJSONArray("top_artists")),"artists");
            displayed=rows(obj.optJSONArray("top_tracks"));
            header.addView(heading("Lo más escuchado"));
        } else if (path.equals("downloads")) {
            actions(pill("Añadir música",true,this::addMusic),pill("Limpiar finalizadas",false,
                ()->mutate("DELETE","downloads/finished",null,r->load())));
            type="downloads";
            boolean running=false;
            for (JSONObject j:displayed) if (busy(j)) running=true;
            if (running) ui.postDelayed(reloadJobs,2500);
            if (displayed.isEmpty()) note("Pega un enlace o escribe el artista y el título de la canción.");
        } else if (path.equals("queue")) {
            for (int i=0;i<music.player.getMediaItemCount();i++) displayed.add(music.at(i));
            if (displayed.isEmpty()) note("Elige una canción para empezar.");
            else offset=music.player.getCurrentMediaItemIndex()+1;
        } else if (path.equals("lyrics")) {
            lyricPage(obj);
        } else if (path.equals("albums") || path.equals("artists") || path.equals("playlists")) {
            categories();
            type=path;
            if (path.equals("playlists")) actions(pill("Nueva lista",true,()->createList(null)));
            if (displayed.isEmpty()) note("Todavía no hay elementos en esta sección.");
        } else {
            if (path.startsWith("tracks")) {
                categories();
                actions(link("Recientes","tracks"),link("Título","tracks?sort=title"),link("Artista","tracks?sort=artist"),link("Favoritas","smart/liked"));
            }
            if (path.startsWith("artist?")) shelf("Discografía",rows(obj.optJSONArray("albums")),"albums");
            if (path.startsWith("playlists/")) {
                actions(pill("Renombrar",false,()->prompt("Nombre de la lista",field(obj,"name"),name->
                    mutate("PATCH",path,body("name",name),r->{ page=new Page(path,name); render(); }))),
                    pill("Eliminar lista",false,()->confirm("¿Eliminar la lista sin borrar las canciones?",()->
                    mutate("DELETE",path,null,r->tab("playlists","Listas")))));
            }
            if (!displayed.isEmpty()) {
                actions(pill("Reproducir",true,()->music.play(displayed,0)),pill("Aleatorio",false,()->{
                    music.play(displayed,new Random().nextInt(displayed.size()));
                    music.player.setShuffleModeEnabled(true);
                }));
                note(displayed.size()+" canciones");
            } else note("Todavía no hay canciones aquí.");
        }
        list.setAdapter(new Rows(type,displayed));
        if (offset>0) list.setSelection(offset);
    }

    private TextView scene(String name,int index) {
        return pill(name,getSharedPreferences("onda",0).getInt("scene",0)==index,()->{
            getSharedPreferences("onda",0).edit().putInt("scene",index).apply();
            backdrop.setScene(index);
            render();
        });
    }
    private TextView color(String name,int color) {
        TextView b=pill(name,false,()->{
            accent=color;
            getSharedPreferences("onda",0).edit().putInt("accent",accent).apply();
            render();
        });
        b.setTextColor(color);
        return b;
    }
    private boolean busy(JSONObject j) {
        return "running".equals(field(j,"status")) || "queued".equals(field(j,"status"));
    }
    private final class Rows extends BaseAdapter {
        final String type;
        final List<JSONObject> items;
        Rows(String type,List<JSONObject> items) { this.type=type; this.items=items; }
        public int getCount() { return items.size(); }
        public JSONObject getItem(int i) { return items.get(i); }
        public long getItemId(int i) { return i; }
        @Override public View getView(int i,View recycled,ViewGroup parent) {
            JSONObject t=getItem(i);
            if (type.equals("version")) return versionRow(t);
            Row row=recycled==null?new Row():(Row)recycled.getTag();
            boolean job=type.equals("downloads"), track=type.isEmpty(), queue=page.path.equals("queue");
            boolean current=track && music.current()!=null && (queue?music.player.getCurrentMediaItemIndex()==i:
                field(music.current(),"id").equals(field(t,"id")));
            api.image(row.art,t,true);
            row.title.setTextColor(current?accent:PAPER);
            row.title.setText(track||job?field(t,"title"):field(t,"name"));
            String subtitle=field(t,"artist");
            if (job) {
                if (row.title.length()==0) row.title.setText(field(t,"input"));
                String status=field(t,"status");
                subtitle=busy(t)?("queued".equals(status)?"En cola":"Descargando  ·  "+Math.round(t.optDouble("progress",0)*100)+" %"):
                    ("error".equals(status)?"Error":"Completada");
                if (!field(t,"message").isEmpty()) subtitle+="  ·  "+field(t,"message");
            } else if (!track) subtitle=(subtitle.isEmpty()?"":subtitle+"  ·  ")+t.optInt("tracks")+" canciones";
            row.subtitle.setText(subtitle);
            row.time.setText(track?time((long)(t.optDouble("duration",0)*1000)):"");
            row.menu.setVisibility(track||job?View.VISIBLE:View.GONE);
            row.menu.setOnClickListener(v->{ if (job) jobMenu(t); else menu(t,i); });
            surface(row.view,current?0x1829EBC5:CLEAR,12,()->{
                if (job) jobMenu(t);
                else if (!track) open(type,t);
                else if (queue) { music.player.seekTo(i,0); music.command("play",0); load(); }
                else music.play(items,i);
            });
            return row.view;
        }
    }

    private final class Row {
        final LinearLayout view=box(true);
        final ImageView art=new ImageView(MainActivity.this);
        final TextView title=label("",15,PAPER,true), subtitle=label("",13,SOFT,false), time=label("",12,SOFT,false);
        final Icon menu=icon(MORE,"Opciones",SOFT,()->{});
        Row() {
            view.setTag(this);
            view.setPadding(dp(18),dp(8),dp(4),dp(8));
            art.setBackground(shape(PANEL,10));
            art.setClipToOutline(true);
            art.setScaleType(ImageView.ScaleType.CENTER_CROP);
            view.addView(art,lp(dp(50),dp(50)));
            view.addView(space(13));
            LinearLayout labels=box(false);
            labels.addView(title);
            labels.addView(space(4));
            labels.addView(subtitle);
            view.addView(labels,grow());
            view.addView(space(6));
            view.addView(time);
            view.addView(menu);
        }
    }

    private void prompt(String title,String value,Consumer<String> done) {
        EditText e=input(title,value);
        e.setSelectAllOnFocus(true);
        AlertDialog d=new AlertDialog.Builder(this).setTitle(title).setView(e)
            .setPositiveButton("Aceptar",(dialog,which)->{
                String s=e.getText().toString().trim();
                if (!s.isEmpty()) done.accept(s);
            }).setNegativeButton("Cancelar",null).show();
        e.requestFocus();
        d.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE);
    }
    private void confirm(String message,Runnable task) {
        new AlertDialog.Builder(this).setMessage(message).setNegativeButton("Cancelar",null)
            .setPositiveButton("Eliminar",(dialog,which)->task.run()).show();
    }
    private void options(String title,LinkedHashMap<String,Runnable> items) {
        List<Runnable> handlers=new ArrayList<>(items.values());
        new AlertDialog.Builder(this).setTitle(title).setItems(items.keySet().toArray(new String[0]),
            (dialog,i)->handlers.get(i).run()).show();
    }
    private void addMusic() { prompt("Enlace o artista y canción","",this::download); }
    private boolean direct(String term) { return term.matches("(?i)^(https?://|spotify:).*"); }
    private void versions(String term,String source,int number) {
        String path="versions?q="+android.net.Uri.encode(term)+"&page="+number+"&source="+android.net.Uri.encode(source);
        if (page.path.startsWith("versions?")) { page=new Page(path,"Versiones"); render(); }
        else go(path,"Versiones");
    }
    private void download(String input) {
        if (!direct(input)) { versions(input,"",1); return; }
        mutate("POST","downloads",body("input",input),r->tab("downloads","Descargas"));
    }
    private View versionRow(JSONObject t) {
        LinearLayout row=box(true), copy=box(false);
        pad(row,18,11);
        boolean saved=t.optInt("track_id")>0;
        String length=t.optInt("duration")>0?"  ·  "+time(t.optLong("duration")*1000):"";
        String info=field(t,"source")+length+"  ·  "+field(t,"kind");
        TextView summary=label(info,12,accent,true);
        summary.setSingleLine(false);
        copy.addView(summary);
        copy.addView(space(5));
        TextView name=label(field(t,"title"),16,PAPER,true);
        name.setSingleLine(false);
        name.setMaxLines(3);
        copy.addView(name);
        copy.addView(space(4));
        copy.addView(label(field(t,"artist")+(saved?"  ·  En tu biblioteca":""),13,SOFT,false));
        row.addView(copy,grow());
        Runnable choose=()->{
            if (saved) {
                mutate("GET","tracks/"+t.optInt("track_id"),null,song->music.play(Collections.singletonList(song),0));
                return;
            }
            new AlertDialog.Builder(this).setTitle(field(t,"title"))
                .setMessage(info+"\n"+field(t,"artist")+"\n\n"+field(t,"url"))
                .setPositiveButton("Descargar",(dialog,which)->mutate("POST","downloads",
                    body("input",field(t,"url"),"selected",true),r->tab("downloads","Descargas")))
                .setNeutralButton("Abrir fuente",(dialog,which)->{
                    android.net.Uri link=android.net.Uri.parse(field(t,"url"));
                    if ("https".equals(link.getScheme())) try { startActivity(new Intent(Intent.ACTION_VIEW,link)); }
                    catch (ActivityNotFoundException e) { failed("No hay navegador disponible"); }
                }).setNegativeButton("Cancelar",null).show();
        };
        row.addView(icon(saved?PLAY:DOWN,saved?"Reproducir":"Elegir versión",accent,choose));
        surface(row,CLEAR,16,choose);
        return row;
    }
    private void jobMenu(JSONObject t) {
        String path="downloads/"+field(t,"id");
        LinkedHashMap<String,Runnable> items=new LinkedHashMap<>();
        if (busy(t)) items.put("Cancelar descarga",()->mutate("DELETE",path,null,r->load()));
        if (field(t,"status").equals("error")) items.put("Reintentar",()->mutate("POST",path+"/retry",null,r->load()));
        if (t.optInt("track_id")>0) items.put("Reproducir",()->mutate("GET","tracks/"+field(t,"track_id"),null,
            song->music.play(Collections.singletonList(song),0)));
        items.put("Cerrar",()->{});
        options(field(t,"message"),items);
    }
    private void createList(JSONObject t) {
        prompt("Nombre de la lista","",name->mutate("POST","playlists",body("name",name),p->{
            if (t!=null) addTo(p,t); else tab("playlists","Listas");
        }));
    }
    private void addTo(JSONObject p,JSONObject t) {
        mutate("POST","playlists/"+field(p,"id")+"/tracks",body("track_ids",new JSONArray().put(t.optInt("id"))),
            r->{ failed("Añadida a "+field(p,"name")); if (page.path.startsWith("playlists")) load(); });
    }
    private void chooseList(JSONObject track) {
        OndaApi source=api;
        api.request("GET","playlists",null,value->{
            if (isDestroyed() || !connected || api!=source || !(value instanceof JSONArray)) return;
            LinkedHashMap<String,Runnable> items=new LinkedHashMap<>();
            items.put("+ Nueva lista",()->createList(track));
            for (JSONObject p:rows((JSONArray)value))
                items.put(field(p,"name")+"  ·  "+field(p,"id"),()->addTo(p,track));
            options("Añadir a lista",items);
        },(code,msg)->failed(msg));
    }
    private void like(JSONObject t) {
        int wanted=t.optInt("liked")==1?0:1;
        mutate("PATCH","tracks/"+field(t,"id"),body("liked",wanted==1),updated->{
            ArrayList<JSONObject> copy=new ArrayList<>(displayed);
            copy.add(t);
            for (int i=0;i<music.player.getMediaItemCount();i++) copy.add(music.at(i));
            for (JSONObject item:copy) if (item!=null && item.optInt("id")==t.optInt("id")) {
                try { item.put("liked",wanted); } catch (JSONException ignored) {}
            }
            updateIcons();
            if (page.path.equals("smart/liked")) load();
            else failed(wanted==1?"Guardada en favoritas":"Quitada de favoritas");
        });
    }
    private void reorder(int i,int delta) {
        ArrayList<JSONObject> ordered=new ArrayList<>(displayed);
        Collections.swap(ordered,i,i+delta);
        JSONArray ids=new JSONArray();
        for (JSONObject row:ordered) ids.put(row.optInt("id"));
        mutate("PUT",page.path+"/order",body("track_ids",ids),r->load());
    }
    private void menu(JSONObject t,int i) {
        String path=page.path;
        LinkedHashMap<String,Runnable> items=new LinkedHashMap<>();
        items.put(t.optInt("liked")==1?"Quitar de favoritas":"Guardar en favoritas",()->like(t));
        items.put("Añadir a una lista",()->chooseList(t));
        if (path.equals("queue")) {
            items.put("Quitar de la cola",()->{ music.player.removeMediaItem(i); load(); });
            if (i>0) items.put("Subir en la cola",()->{ music.player.moveMediaItem(i,i-1); load(); });
        } else {
            items.put("Reproducir después",()->music.enqueue(t,true));
            items.put("Añadir a la cola",()->music.enqueue(t,false));
        }
        if (path.startsWith("playlists/")) {
            items.put("Quitar de esta lista",()->mutate("DELETE",path+"/tracks/"+field(t,"id"),null,r->load()));
            if (i>0) items.put("Subir",()->reorder(i,-1));
            if (i+1<displayed.size()) items.put("Bajar",()->reorder(i,1));
        }
        items.put("Ver artista",()->open("artists",body("name",field(t,"artist"))));
        if (!field(t,"album").isEmpty()) items.put("Ver álbum",()->open("albums",body("name",field(t,"album"),"artist",field(t,"album_artist"))));
        items.put("Editar título",()->prompt("Título",field(t,"title"),title->mutate("PATCH","tracks/"+field(t,"id"),
            body("title",title),r->{ if (list!=null) load(); })));
        items.put("Eliminar canción",()->confirm("Se borrará el archivo del servidor. ¿Eliminar «"+field(t,"title")+"»?",
            ()->mutate("DELETE","tracks/"+field(t,"id"),null,r->{
                for (int j=music.player.getMediaItemCount()-1;j>=0;j--)
                    if (music.at(j).optInt("id")==t.optInt("id")) music.player.removeMediaItem(j);
                if (list!=null) load();
            })));
        options(field(t,"title"),items);
    }
    private int visualStyle() {
        int value=getSharedPreferences("onda",0).getInt("visual",0);
        return value>=0 && value<RhythmView.STYLES.length?value:0;
    }

    private void visualMenu() {
        String[] names=RhythmView.STYLES.clone();
        for (int i=0;i<names.length-1;i++)
            names[i]=(i<9?"Barras  ·  ":"Efecto  ·  ")+names[i];
        new AlertDialog.Builder(this).setTitle("Visualizador")
            .setSingleChoiceItems(names,visualStyle(),(dialog,index)->{
                getSharedPreferences("onda",0).edit().putInt("visual",index).apply();
                dialog.dismiss();
                render();
            }).setNegativeButton("Cerrar",null).show();
    }

    private void sleepMenu() {
        LinkedHashMap<String,Runnable> items=new LinkedHashMap<>();
        for (int minutes:new int[]{15,30,45,60,90})
            items.put(minutes+" minutos",()->{ music.sleep(minutes); failed("Se pausará en "+minutes+" min"); });
        items.put("Desactivar",()->music.sleep(0));
        long left=(music.sleepUntil-SystemClock.elapsedRealtime()+59999)/60000;
        options(left>0?"Quedan "+left+" min":"Temporizador",items);
    }

    private void resetControls() {
        shown=null;
        toggle=heart=shuffle=repeat=null;
        elapsed=remaining=one=null;
        seek=null;
        rhythm=null;
        miniProgress=null;
        dragging=false;
        lyrics=Collections.emptyList();
        lyricViews.clear();
        activeLine=-1;
    }
    private void miniPlayer() {
        mini.removeAllViews();
        pad(mini,0,0);
        shown=music.current();
        if (shown==null) { miniProgress=null; toggle=null; return; }
        LinearLayout row=box(true);
        row.setPadding(dp(10),dp(8),dp(4),dp(8));
        surface(row,0xFF25263B,18,()->go("now","Reproduciendo"));
        row.addView(cover(api,shown,44,true));
        row.addView(space(12));
        LinearLayout text=box(false);
        text.addView(label(field(shown,"title"),14,PAPER,true));
        text.addView(space(4));
        text.addView(label(field(shown,"artist"),12,SOFT,false));
        row.addView(text,grow());
        toggle=icon(PLAY,"Reproducir",PAPER,this::togglePlayback);
        row.addView(toggle);
        row.addView(icon(NEXT,"Siguiente",PAPER,()->music.command("next",0)));
        pad(mini,12,4);
        mini.addView(row);
        miniProgress=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);
        miniProgress.setMax(1000);
        miniProgress.setProgressTintList(ColorStateList.valueOf(accent));
        mini.addView(miniProgress,lp(FILL,dp(4)));
        updateIcons();
    }
    private void togglePlayback() { music.command(music.active()?"pause":"play",0); }

    private void now() {
        shown=music.current();
        ScrollView scroll=new ScrollView(this);
        LinearLayout panel=box(false);
        pad(panel,22,10);
        panel.setGravity(Gravity.CENTER_HORIZONTAL);
        scroll.addView(panel);
        body.addView(scroll,lp(FILL,FILL));
        int width=getResources().getConfiguration().screenWidthDp;
        int height=getResources().getConfiguration().screenHeightDp;
        int size=Math.max(120,Math.min(Math.min(width-54,420),Math.max(180,height-410)));
        ImageView art=cover(api,shown,size,false);
        art.setElevation(dp(10));
        FrameLayout stage=new FrameLayout(this);
        stage.setBackground(shape(PANEL,18));
        stage.setClipToOutline(true);
        stage.addView(art,FILL,FILL);
        int preset=visualStyle();
        if (preset!=RhythmView.OFF) {
            rhythm=new RhythmView(this,music,shown.optInt("id"),preset,accent);
            stage.addView(rhythm,FILL,FILL);
        }
        panel.addView(stage,lp(size,size));
        stage.setOnTouchListener(new View.OnTouchListener() {
            float x;
            public boolean onTouch(View v,MotionEvent event) {
                if (event.getAction()==MotionEvent.ACTION_DOWN) x=event.getX();
                if (event.getAction()==MotionEvent.ACTION_UP && Math.abs(event.getX()-x)>dp(70))
                    music.command(event.getX()<x?"next":"prev",0);
                return true;
            }
        });
        panel.addView(space(12));
        panel.addView(pill("Visualizador · "+RhythmView.STYLES[preset],false,this::visualMenu),lp(WRAP,dp(44)));
        panel.addView(space(14));
        LinearLayout info=box(true), names=box(false);
        names.addView(label(field(shown,"title"),23,PAPER,true));
        names.addView(space(6));
        names.addView(label(field(shown,"artist"),16,SOFT,false));
        info.addView(names,grow());
        heart=icon(HEART,"Favorita",PAPER,()->like(shown));
        info.addView(heart);
        panel.addView(info);
        panel.addView(space(10));
        seek=new SeekBar(this);
        seek.setMax(1000);
        seek.setProgressTintList(ColorStateList.valueOf(accent));
        seek.setThumbTintList(ColorStateList.valueOf(accent));
        seek.setContentDescription("Posición");
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onStartTrackingTouch(SeekBar s) { dragging=true; }
            public void onProgressChanged(SeekBar s,int progress,boolean user) {
                if (user && elapsed!=null) elapsed.setText(time(duration()*progress/1000));
            }
            public void onStopTrackingTouch(SeekBar s) {
                music.command("seek",duration()*s.getProgress()/1000);
                dragging=false;
            }
        });
        panel.addView(seek,lp(FILL,dp(40)));
        LinearLayout times=box(true);
        elapsed=label("0:00",12,SOFT,false);
        remaining=label("",12,SOFT,false);
        times.addView(elapsed,grow());
        times.addView(remaining);
        panel.addView(times);
        LinearLayout controls=box(true);
        controls.setGravity(Gravity.CENTER);
        shuffle=icon(SHUFFLE,"Aleatorio",SOFT,()->music.player.setShuffleModeEnabled(!music.player.getShuffleModeEnabled()));
        controls.addView(shuffle);
        controls.addView(icon(PREV,"Anterior",PAPER,()->music.command("prev",0)));
        toggle=icon(PLAY,"Reproducir",BG,this::togglePlayback);
        surface(toggle,accent,40,this::togglePlayback);
        controls.addView(toggle,lp(dp(70),dp(70)));
        controls.addView(icon(NEXT,"Siguiente",PAPER,()->music.command("next",0)));
        repeat=icon(REPEAT,"Repetir",SOFT,()->music.player.setRepeatMode((music.player.getRepeatMode()+1)%3));
        controls.addView(repeat);
        panel.addView(controls,lp(FILL,dp(84)));
        one=label("",12,accent,true);
        panel.addView(one);
        LinearLayout bottom=box(true);
        bottom.setGravity(Gravity.CENTER);
        bottom.addView(link("Letra","lyrics"));
        bottom.addView(space(10));
        bottom.addView(link("Cola","queue"));
        bottom.addView(icon(MORE,"Opciones",PAPER,()->menu(shown,-1)));
        panel.addView(bottom);
        updateIcons();
    }

    private void lyricPage(JSONObject data) {
        lyricViews.clear();
        activeLine=-1;
        lyrics=Lyrics.parse(field(data,"synced"));
        header.addView(heading(field(shown,"title")));
        if (lyrics.isEmpty()) {
            String plain=field(data,"plain");
            note(plain.isEmpty()?"Sin letra disponible.":plain);
        }
        for (Lyrics l:lyrics) {
            TextView t=label(l.text,21,SOFT,true);
            t.setSingleLine(false);
            pad(t,20,10);
            t.setOnClickListener(v->music.command("seek",l.ms));
            header.addView(t);
            lyricViews.add(t);
        }
        actions(pill("Actualizar letra",false,()->mutate("POST","tracks/"+field(shown,"id")+"/lyrics/refresh",null,r->load())));
        header.addView(space(180));
    }
    private void updateIcons() {
        if (toggle==null || music==null || shown==null) return;
        boolean playing=music.active();
        toggle.symbol(playing?PAUSE:PLAY,heart==null?PAPER:BG,true);
        toggle.setContentDescription(playing?"Pausar":"Reproducir");
        if (heart==null) return;
        boolean liked=shown.optInt("liked")==1;
        heart.symbol(HEART,liked?PINK:SOFT,liked);
        if (rhythm!=null) rhythm.invalidate();
        shuffle.symbol(SHUFFLE,music.player.getShuffleModeEnabled()?accent:SOFT,false);
        int mode=music.player.getRepeatMode();
        repeat.symbol(REPEAT,mode==Player.REPEAT_MODE_OFF?SOFT:accent,false);
        one.setText(mode==Player.REPEAT_MODE_ONE?"Repetir canción":mode==Player.REPEAT_MODE_ALL?"Repetir cola":"");
    }

    @Override public void changed() {
        if (!connected || isDestroyed()) return;
        if (shown!=music.current()) {
            if (page.path.equals("now") || page.path.equals("lyrics")) render();
            else {
                miniPlayer();
                if (list!=null) list.invalidateViews();
            }
        } else updateIcons();
    }
    private static String time(long millis) {
        long seconds=Math.max(0,millis/1000);
        return String.format(Locale.ROOT,"%d:%02d",seconds/60,seconds%60);
    }
    private long duration() {
        long d=music.player.getDuration();
        return d>0?d:shown==null?0:(long)(shown.optDouble("duration",0)*1000);
    }
    private final Runnable pulse=new Runnable() {
        @Override public void run() {
            if (connected && music!=null && music.current()!=null && !dragging) {
                long pos=music.player.getCurrentPosition(), total=duration();
                int fraction=(int)(1000*pos/Math.max(1,total));
                if (seek!=null) {
                    seek.setProgress(fraction);
                    elapsed.setText(time(pos));
                    remaining.setText(time(total));
                }
                if (miniProgress!=null) miniProgress.setProgress(fraction);
                int index=-1;
                while (index+1<lyrics.size() && lyrics.get(index+1).ms<=pos) index++;
                if (activeLine!=index) {
                    if (activeLine>=0) lyricViews.get(activeLine).setTextColor(SOFT);
                    activeLine=index;
                    if (index>=0) {
                        TextView line=lyricViews.get(index);
                        line.setTextColor(accent);
                        list.smoothScrollBy(line.getTop()+header.getTop()-list.getHeight()/3,300);
                    }
                }
            }
            if (resumed) ui.postDelayed(this,350);
        }
    };
}
