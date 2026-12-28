package br.kevin.recuperafoto;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.PendingIntent;
import android.content.ContentUris;
import android.content.ContentValues;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.media.MediaMetadataRetriever;
import android.media.MediaScannerConnection;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.provider.Settings;
import android.text.format.DateFormat;
import android.util.LruCache;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.widget.AbsListView;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.GridView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.RandomAccessFile;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

// Kevin Mídia Apagada 2.0 (antes Kevin Recupera Foto) — cacador de copias sobreviventes, sem root.
// 2.0: PT/EN/ES igual ao Kevin Aviao: abre sempre em portugues na
// primeira vez, botao PT/EN/ES pra escolher e a escolha fica salva.
// Nao segue o idioma do celular.
// 1.1: grade virtualizada fora da rolagem, celula reaproveitada, miniatura
// decodificada em segundo plano com cache, tela atualizada em lotes.
// Sem conta, sem anuncio, sem internet. Tudo fica no aparelho.
public class MainActivity extends Activity {
    static final int COR_FUNDO = 0xFF0B1220, COR_CARD = 0xFF16213A, COR_TEXTO = 0xFFF3F6FF,
            COR_SUAVE = 0xFFA9B7D0, COR_VERDE = 0xFF10B981, COR_AMBAR = 0xFFF59E0B;
    static final String[] ORIGENS = {"Lixeira", "Miniatura", "Cópia de app", "Escondida", "Órfã"};
    // Idioma da tela: 0 portugues, 1 ingles, 2 espanhol.
    // Primeira vez sempre portugues (igual ao Kevin Aviao), mesmo com o
    // celular em chines ou outro idioma; a pessoa escolhe no botao
    // PT/EN/ES e a escolha fica salva. Nao segue o idioma do celular.
    // Origem/tipo internos continuam em portugues (codigo), so a tela traduz.
    int idioma = 0;
    String tr(String pt, String en, String es) { return idioma == 1 ? en : idioma == 2 ? es : pt; }
    String nomeApp() { return tr("Kevin Mídia Apagada", "Kevin Deleted Media", "Kevin Medios Borrados"); }
    String pastaRecuperadas() { return tr("Recuperadas", "Recovered", "Recuperados"); }
    String origemLegivel(String origem) {
        switch (origem) {
            case "Lixeira": return tr("Lixeira", "Trash", "Papelera");
            case "Miniatura": return tr("Miniatura", "Thumbnail", "Miniatura");
            case "Cópia de app": return tr("Cópia de app", "App copy", "Copia de app");
            case "Escondida": return tr("Escondida", "Hidden", "Oculta");
            default: return tr("Órfã", "Orphan", "Huérfano");
        }
    }
    String tipoLegivel(String tipo) {
        switch (tipo) {
            case "Vídeo": return tr("Vídeo", "Video", "Video");
            case "Áudio": return tr("Áudio", "Audio", "Audio");
            default: return tr("Foto", "Photo", "Foto");
        }
    }
    static final Set<String> EXT_FOTO = new HashSet<>(Arrays.asList("jpg","jpeg","png","gif","webp","bmp","heic","heif","avif"));
    static final Set<String> EXT_VIDEO = new HashSet<>(Arrays.asList("mp4","mov","mkv","webm","3gp","avi","m4v"));
    static final Set<String> EXT_AUDIO = new HashSet<>(Arrays.asList("mp3","m4a","aac","ogg","opus","wav","flac","amr"));

    static class Achado {
        String nome, caminho, origem, tipo, mime;
        long tamanho, data, offset = -1, comprimento = -1;
        Uri uri;
        boolean selecionado, duplicada;
        String sha; long dhash; boolean dhashOk;
        String chave() { return caminho + "@" + offset; }
    }

    final List<Achado> todos = new ArrayList<>();
    final List<Achado> visiveis = new ArrayList<>();
    final Set<String> vistos = new HashSet<>();
    final Handler ui = new Handler(Looper.getMainLooper());
    ExecutorService exec = Executors.newSingleThreadExecutor();
    // Miniaturas: pool separado, nunca na thread principal.
    final ExecutorService execMini = Executors.newFixedThreadPool(4);
    final LruCache<String, Bitmap> cacheMini = new LruCache<String, Bitmap>(
            (int) Math.min(24L * 1024 * 1024, Runtime.getRuntime().maxMemory() / 8)) {
        @Override protected int sizeOf(String chave, Bitmap bm) { return bm.getByteCount(); }
    };
    final Set<String> miniEmAndamento = Collections.synchronizedSet(new HashSet<>());
    volatile boolean cancelado, varrendo, apagando, recuperando;
    final List<Achado> aguardandoSistema = new ArrayList<>();
    int arquivosOlhados;
    long ultimaAtualizacaoTela;
    boolean atualizacaoAgendada;

    TextView status, resumo, titulo, vazio;
    LinearLayout raiz;
    ProgressBar progresso;
    GridView grade;
    ReguaRolagem regua;
    TextView bolhaRegua;
    Spinner filtroTipo, filtroOrigem, ordenar;
    EditText busca;
    Button btnRapida, btnProfunda, btnParar, btnOpcoes, btnRecuperar, btnApagar, btnIdioma;
    // Achados guardados ao trocar de idioma (recreate remonta a tela).
    static List<Achado> todosGuardados;
    static int[] filtrosGuardados;
    static String buscaGuardada;
    LinearLayout painelOpcoes;
    FrameLayout areaGrade;
    Adaptador adaptador;

    int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density + 0.5f); }

    GradientDrawable fundo(int cor, int raio) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(cor); g.setCornerRadius(dp(raio));
        return g;
    }
    TextView texto(String s, int tam, int cor, boolean negrito) {
        TextView t = new TextView(this);
        t.setText(s); t.setTextSize(tam); t.setTextColor(cor);
        if (negrito) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }
    Button botao(String s, int corFundo, int corTexto) { return botao(s, corFundo, corTexto, 52); }
    Button botao(String s, int corFundo, int corTexto, int alturaDp) {
        Button b = new Button(this);
        b.setText(s); b.setTextSize(15); b.setTextColor(corTexto);
        b.setBackground(fundo(corFundo, 12)); b.setAllCaps(false);
        b.setMaxLines(2); b.setPadding(dp(6), dp(2), dp(6), dp(2));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(alturaDp), 1);
        lp.setMargins(dp(4), dp(3), dp(4), dp(3));
        b.setLayoutParams(lp);
        return b;
    }
    LinearLayout linha() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.HORIZONTAL);
        return l;
    }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        idioma = getSharedPreferences("kevin-midia-apagada", MODE_PRIVATE).getInt("idioma", 0);
        if (idioma < 0 || idioma > 2) idioma = 0;
        // Raiz SEM rolagem: a grade ocupa o resto da tela e rola sozinha,
        // virtualizada (so desenha as celulas visiveis). Na 1.0 a grade
        // ficava dentro de um ScrollView com altura de todas as linhas e
        // renderizava centenas de celulas de uma vez: travava o Xiaomi.
        raiz = new LinearLayout(this);
        raiz.setOrientation(LinearLayout.VERTICAL);
        raiz.setBackgroundColor(COR_FUNDO);
        // Android 15 (targetSdk 35) desenha atras das barras do sistema:
        // sem isto o titulo fica atras da barra de status e o botao
        // Recuperar atras dos botoes de navegacao (visto no Xiaomi na 1.2).
        if (Build.VERSION.SDK_INT >= 30) getWindow().setDecorFitsSystemWindows(false);
        getWindow().setStatusBarColor(COR_FUNDO);
        getWindow().setNavigationBarColor(COR_FUNDO);
        raiz.setPadding(dp(14), dp(12), dp(14), dp(10));
        raiz.setOnApplyWindowInsetsListener((v, insets) -> {
            android.graphics.Insets barras = insets.getInsets(WindowInsets.Type.systemBars());
            v.setPadding(dp(14) + barras.left, dp(12) + barras.top,
                    dp(14) + barras.right, dp(10) + barras.bottom);
            return WindowInsets.CONSUMED;
        });

        LinearLayout linhaTitulo = linha();
        titulo = texto(nomeApp(), 25, COR_TEXTO, true);
        titulo.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1));
        linhaTitulo.addView(titulo);
        btnIdioma = new Button(this);
        btnIdioma.setText(idioma == 1 ? "🇺🇸 EN" : idioma == 2 ? "🇪🇸 ES" : "🇧🇷 PT");
        btnIdioma.setTextSize(14); btnIdioma.setTextColor(COR_TEXTO);
        btnIdioma.setBackground(fundo(COR_CARD, 12)); btnIdioma.setAllCaps(false);
        btnIdioma.setPadding(dp(8), dp(2), dp(8), dp(2));
        btnIdioma.setLayoutParams(new LinearLayout.LayoutParams(dp(92), dp(44)));
        btnIdioma.setContentDescription(tr("Idioma: português. Toque para mudar",
                "Language: English. Tap to change", "Idioma: español. Toca para cambiar"));
        btnIdioma.setOnClickListener(v -> trocarIdioma());
        linhaTitulo.addView(btnIdioma);
        raiz.addView(linhaTitulo);
        raiz.addView(texto(tr("Acha foto, vídeo e áudio apagados que ainda têm cópia escondida no celular. Você recupera ou apaga pra sempre.", "Finds deleted photos, videos and audio that still have a hidden copy on your phone. Recover them or delete them forever.", "Encuentra fotos, videos y audios borrados que aún tienen una copia oculta en tu celular. Recupéralos o bórralos para siempre."), 14, COR_SUAVE, false));

        LinearLayout aviso = new LinearLayout(this);
        aviso.setOrientation(LinearLayout.VERTICAL);
        aviso.setBackground(fundo(0xFF2A2110, 14));
        aviso.setPadding(dp(12), dp(8), dp(12), dp(8));
        LinearLayout.LayoutParams avLp = new LinearLayout.LayoutParams(-1, -2);
        avLp.setMargins(0, dp(12), 0, dp(6)); aviso.setLayoutParams(avLp);
        aviso.addView(texto(tr("Verdade antes de começar", "The truth before you start", "La verdad antes de empezar"), 15, COR_AMBAR, true));
        aviso.addView(texto(tr("Foto apagada de vez da memória interna quase nunca volta. Este programa procura o que sobrevive: lixeira (uns 30 dias), miniatura escondida, cópia de aplicativo, pasta escondida e arquivo órfão. Sem conta, sem anúncio, sem internet.", "A photo truly deleted from internal storage almost never comes back. This app looks for what survives: trash (about 30 days), hidden thumbnails, app copies, hidden folders and orphan files. No account, no ads, no internet.", "Una foto borrada de verdad de la memoria interna casi nunca vuelve. Este programa busca lo que sobrevive: papelera (unos 30 días), miniaturas ocultas, copias de aplicaciones, carpetas ocultas y archivos huérfanos. Sin cuenta, sin anuncios, sin internet."), 13, COR_TEXTO, false));

        LinearLayout l1 = linha();
        btnRapida = botao(tr("Busca rápida", "Quick search", "Búsqueda rápida"), COR_VERDE, Color.WHITE);
        btnProfunda = botao(tr("Busca profunda", "Deep search", "Búsqueda profunda"), COR_AMBAR, 0xFF201300);
        btnParar = botao(tr("Parar", "Stop", "Parar"), 0xFF7F1D1D, Color.WHITE);
        btnParar.setVisibility(View.GONE);
        l1.addView(btnRapida); l1.addView(btnProfunda); l1.addView(btnParar);
        raiz.addView(l1);

        LinearLayout l2 = linha();
        Button btnPerm = botao(tr("Todos os arquivos", "All files", "Todos los archivos"), COR_CARD, COR_TEXTO, 44);
        Button btnDup = botao(tr("Achar duplicadas", "Find duplicates", "Buscar duplicados"), COR_CARD, COR_TEXTO, 44);
        l2.addView(btnPerm); l2.addView(btnDup);

        LinearLayout l3 = linha();
        Button btnFotos = botao(tr("Lixeira do Google Fotos", "Google Photos trash", "Papelera Google Fotos"), COR_CARD, COR_SUAVE, 44);
        Button btnGaleria = botao(tr("Abrir galeria do celular", "Open phone gallery", "Abrir galería del celular"), COR_CARD, COR_SUAVE, 44);
        l3.addView(btnFotos); l3.addView(btnGaleria);

        status = texto(tr("Toque em Busca rápida pra começar. A profunda olha pasta por pasta e demora mais.", "Tap Quick search to start. Deep search looks folder by folder and takes longer.", "Toca Búsqueda rápida para empezar. La profunda mira carpeta por carpeta y tarda más."), 14, COR_SUAVE, false);
        status.setPadding(0, dp(8), 0, dp(4));
        raiz.addView(status);
        progresso = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progresso.setVisibility(View.GONE);
        raiz.addView(progresso);
        resumo = texto("", 15, COR_TEXTO, true);
        resumo.setPadding(0, dp(6), 0, dp(2));
        raiz.addView(resumo);

        busca = new EditText(this);
        busca.setHint(tr("Procurar pelo nome do arquivo", "Search by file name", "Buscar por nombre de archivo"));
        busca.setTextColor(COR_TEXTO); busca.setHintTextColor(COR_SUAVE);
        busca.setBackground(fundo(COR_CARD, 10)); busca.setPadding(dp(12), dp(8), dp(12), dp(8)); busca.setMinHeight(dp(46));
        busca.addTextChangedListener(new android.text.TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int c, int d) {}
            public void onTextChanged(CharSequence s, int a, int c, int d) { agendarAplicarFiltros(250); }
            public void afterTextChanged(android.text.Editable s) {}
        });

        LinearLayout lf = linha();
        filtroTipo = spinner(new String[]{tr("Tudo", "All", "Todo"), tipoLegivel("Foto"), tipoLegivel("Vídeo"), tipoLegivel("Áudio")});
        filtroOrigem = spinner(new String[]{tr("Toda origem", "All origins", "Todo origen"), origemLegivel("Lixeira"), origemLegivel("Miniatura"), origemLegivel("Cópia de app"), origemLegivel("Escondida"), origemLegivel("Órfã")});
        ordenar = spinner(new String[]{tr("Mais novo", "Newest", "Más nuevo"), tr("Mais velho", "Oldest", "Más viejo"), tr("Maior", "Largest", "Mayor"), tr("Menor", "Smallest", "Menor"), tr("Nome", "Name", "Nombre")});
        lf.addView(filtroTipo); lf.addView(filtroOrigem); lf.addView(ordenar);

        LinearLayout l4 = linha();
        Button btnSelTudo = botao(tr("Selecionar visíveis", "Select visible", "Seleccionar visibles"), COR_CARD, COR_TEXTO, 44);
        Button btnLimparSel = botao(tr("Limpar seleção", "Clear selection", "Limpiar selección"), COR_CARD, COR_TEXTO, 44);
        l4.addView(btnSelTudo); l4.addView(btnLimparSel);
        TextView dica = texto(tr("Recuperar copia pra pasta Recuperadas, sem apagar o original. Apagar pra sempre destrói a cópia selecionada neste celular, sem volta. Toque numa foto pra ver grande. Segure pra tirar da lista.", "Recover copies to the Recovered folder, without deleting the original. Delete forever destroys the selected copy on this phone, with no way back. Tap a photo to see it large. Long-press to remove it from the list.", "Recuperar copia a la carpeta Recuperados, sin borrar el original. Borrar para siempre destruye la copia seleccionada en este celular, sin vuelta. Toca una foto para verla grande. Mantén presionado para quitarla de la lista."), 12, COR_SUAVE, false);

        // Painel de opcoes recolhivel, com rolagem propria e altura limitada,
        // pra grade ficar com a maior parte da tela.
        LinearLayout lOp = linha();
        btnOpcoes = botao(tr("Opções e filtros ▼", "Options and filters ▼", "Opciones y filtros ▼"), COR_CARD, COR_TEXTO);
        lOp.addView(btnOpcoes);
        raiz.addView(lOp);
        painelOpcoes = new LinearLayout(this);
        painelOpcoes.setOrientation(LinearLayout.VERTICAL);
        painelOpcoes.addView(aviso);
        painelOpcoes.addView(l2);
        painelOpcoes.addView(l3);
        painelOpcoes.addView(busca);
        painelOpcoes.addView(lf);
        painelOpcoes.addView(l4);
        painelOpcoes.addView(dica);
        ScrollView rolagemOpcoes = new ScrollView(this);
        rolagemOpcoes.addView(painelOpcoes);
        rolagemOpcoes.setVerticalScrollBarEnabled(true);
        rolagemOpcoes.setFadingEdgeLength(dp(24));
        // Altura do conteudo, limitada a metade da tela: o painel nunca
        // sobrepoe a grade, nao corta fileira no meio e nao empurra o
        // botao Recuperar pra fora (em tela baixa ele rola por dentro).
        int larguraUtil = getResources().getDisplayMetrics().widthPixels - dp(28);
        painelOpcoes.measure(
                View.MeasureSpec.makeMeasureSpec(larguraUtil, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        int alturaPainel = Math.min(painelOpcoes.getMeasuredHeight(),
                (int) (getResources().getDisplayMetrics().heightPixels * 0.50f));
        rolagemOpcoes.setLayoutParams(new LinearLayout.LayoutParams(-1, alturaPainel));
        rolagemOpcoes.setVisibility(View.GONE);
        raiz.addView(rolagemOpcoes);
        painelOpcoes.setTag(rolagemOpcoes);

        grade = new GridView(this);
        grade.setNumColumns(3);
        grade.setHorizontalSpacing(dp(6)); grade.setVerticalSpacing(dp(6));
        grade.setPadding(0, dp(8), dp(30), dp(8));
        // Regua propria arrastavel (a fast scroll do sistema e fina e some).
        grade.setFastScrollEnabled(false);
        grade.setVerticalScrollBarEnabled(false);
        grade.setClipToPadding(false);
        adaptador = new Adaptador();
        grade.setAdapter(adaptador);
        areaGrade = new FrameLayout(this);
        areaGrade.setLayoutParams(new LinearLayout.LayoutParams(-1, 0, 1));
        areaGrade.addView(grade, new FrameLayout.LayoutParams(-1, -1));
        // Regua lateral: arrastar o dedo desce/sobe rapido ate o fim,
        // sem ficar rolando infinito (pedido na 1.3).
        regua = new ReguaRolagem();
        FrameLayout.LayoutParams regLp = new FrameLayout.LayoutParams(dp(30), -1);
        regLp.gravity = Gravity.END;
        regLp.setMargins(0, dp(8), 0, dp(8));
        areaGrade.addView(regua, regLp);
        bolhaRegua = texto("", 14, Color.WHITE, true);
        bolhaRegua.setBackground(fundo(0xFF1F6FEB, 12));
        bolhaRegua.setPadding(dp(12), dp(8), dp(12), dp(8));
        bolhaRegua.setVisibility(View.GONE);
        FrameLayout.LayoutParams bolLp = new FrameLayout.LayoutParams(-2, -2);
        bolLp.gravity = Gravity.END | Gravity.CENTER_VERTICAL;
        bolLp.setMargins(0, 0, dp(38), 0);
        areaGrade.addView(bolhaRegua, bolLp);
        grade.setOnScrollListener(new AbsListView.OnScrollListener() {
            public void onScrollStateChanged(AbsListView v, int estado) {}
            public void onScroll(AbsListView v, int primeiro, int visiveisNaTela, int total) {
                if (regua != null) regua.sincronizar(primeiro, visiveisNaTela, total);
            }
        });
        vazio = texto(tr("Nenhum achado ainda.\nToque em Busca rápida pra começar.", "Nothing found yet.\nTap Quick search to start.", "Nada encontrado aún.\nToca Búsqueda rápida para empezar."), 15, COR_SUAVE, false);
        vazio.setGravity(Gravity.CENTER);
        vazio.setPadding(dp(16), dp(8), dp(16), dp(8));
        areaGrade.addView(vazio, new FrameLayout.LayoutParams(-1, -1));
        // Com Opcoes e filtros aberto a area da grade encolhe e este texto
        // ficava cortado atras dos botoes Recuperar/Apagar (print do
        // na 1.8): atualizarVazio esconde o texto com o painel
        // aberto e sempre que a area ficar baixa demais pras duas linhas.
        areaGrade.addOnLayoutChangeListener((v, esq, topo, dir, baixo, oEsq, oTopo, oDir, oBaixo) -> atualizarVazio());
        raiz.addView(areaGrade);

        // Botao grande FIXO embaixo, sempre visivel (na 1.1 ficava escondido
        // dentro de Opcoes e filtros e ficava escondido).
        LinearLayout linhaAcoes = linha();
        LinearLayout.LayoutParams acoesLp = new LinearLayout.LayoutParams(-1, dp(62));
        acoesLp.setMargins(0, dp(8), 0, 0);
        linhaAcoes.setLayoutParams(acoesLp);
        btnRecuperar = new Button(this);
        btnRecuperar.setTextSize(16);
        btnRecuperar.setMaxLines(2);
        btnRecuperar.setPadding(dp(6), dp(4), dp(6), dp(4));
        btnRecuperar.setTypeface(Typeface.DEFAULT_BOLD);
        btnRecuperar.setAllCaps(false);
        LinearLayout.LayoutParams recLp = new LinearLayout.LayoutParams(0, -1, 1.25f);
        recLp.setMargins(0, 0, dp(4), 0);
        btnRecuperar.setLayoutParams(recLp);
        linhaAcoes.addView(btnRecuperar);
        btnApagar = new Button(this);
        btnApagar.setTextSize(16);
        btnApagar.setMaxLines(2);
        btnApagar.setPadding(dp(6), dp(4), dp(6), dp(4));
        btnApagar.setTypeface(Typeface.DEFAULT_BOLD);
        btnApagar.setAllCaps(false);
        LinearLayout.LayoutParams apaLp = new LinearLayout.LayoutParams(0, -1, 1f);
        apaLp.setMargins(dp(4), 0, 0, 0);
        btnApagar.setLayoutParams(apaLp);
        linhaAcoes.addView(btnApagar);
        raiz.addView(linhaAcoes);

        btnOpcoes.setOnClickListener(v -> {
            ScrollView r = (ScrollView) painelOpcoes.getTag();
            boolean mostrar = r.getVisibility() != View.VISIBLE;
            r.setVisibility(mostrar ? View.VISIBLE : View.GONE);
            btnOpcoes.setText(mostrar ? tr("Opções e filtros ▲", "Options and filters ▲", "Opciones y filtros ▲") : tr("Opções e filtros ▼", "Options and filters ▼", "Opciones y filtros ▼"));
            atualizarVazio();
        });
        btnRapida.setOnClickListener(v -> iniciarVarredura(false));
        btnProfunda.setOnClickListener(v -> iniciarVarredura(true));
        btnParar.setOnClickListener(v -> { cancelado = true; status.setText(tr("Parando a busca...", "Stopping the search...", "Parando la búsqueda...")); });
        btnPerm.setOnClickListener(v -> pedirTodosArquivos());
        btnDup.setOnClickListener(v -> acharDuplicadas());
        btnSelTudo.setOnClickListener(v -> { for (Achado a : visiveis) a.selecionado = true; adaptador.notifyDataSetChanged(); atualizarResumo(); });
        btnLimparSel.setOnClickListener(v -> { for (Achado a : todos) a.selecionado = false; adaptador.notifyDataSetChanged(); atualizarResumo(); });
        btnRecuperar.setOnClickListener(v -> recuperarSelecionadas());
        btnApagar.setOnClickListener(v -> confirmarApagarPraSempre());
        btnFotos.setOnClickListener(v -> abrirApp("com.google.android.apps.photos", tr("Google Fotos não está instalado. Abra a galeria e procure a lixeira.", "Google Photos is not installed. Open the gallery and look for the trash.", "Google Fotos no está instalado. Abre la galería y busca la papelera.")));
        btnGaleria.setOnClickListener(v -> {
            Intent i = new Intent(Intent.ACTION_VIEW);
            i.setType("image/*");
            try { startActivity(i); } catch (Exception e) { toast(tr("Não achei galeria pra abrir.", "No gallery found to open.", "No encontré galería para abrir.")); }
        });
        grade.setOnItemClickListener((p, v, pos, id) -> mostrarDetalhe(visiveis.get(pos)));
        grade.setOnItemLongClickListener((p, v, pos, id) -> {
            Achado a = visiveis.get(pos);
            new AlertDialog.Builder(this).setTitle(tr("Tirar da lista?", "Remove from list?", "¿Quitar de la lista?"))
                    .setMessage(a.nome + "\n\n" + tr("Isso só tira da lista deste programa. Não apaga o arquivo do celular.", "This only removes it from this app list. It does not delete the file from your phone.", "Esto solo lo quita de la lista de este programa. No borra el archivo del celular."))
                    .setPositiveButton(tr("Tirar", "Remove", "Quitar"), (d, w) -> { todos.remove(a); aplicarFiltros(); })
                    .setNegativeButton(tr("Cancelar", "Cancel", "Cancelar"), null).show();
            return true;
        });

        setContentView(raiz);
        raiz.requestApplyInsets();
        if (todosGuardados != null) {
            todos.addAll(todosGuardados);
            for (Achado a : todos) vistos.add(a.chave());
            todosGuardados = null;
            if (filtrosGuardados != null) {
                filtroTipo.setSelection(filtrosGuardados[0]);
                filtroOrigem.setSelection(filtrosGuardados[1]);
                ordenar.setSelection(filtrosGuardados[2]);
                filtrosGuardados = null;
            }
            if (buscaGuardada != null) { busca.setText(buscaGuardada); buscaGuardada = null; }
            aplicarFiltros();
        }
        pedirPermissoesMidia();
        atualizarResumo();
    }

    @Override protected void onDestroy() {
        cancelado = true;
        exec.shutdownNow();
        execMini.shutdownNow();
        super.onDestroy();
    }

    void trocarIdioma() {
        idioma = (idioma + 1) % 3;
        getSharedPreferences("kevin-midia-apagada", MODE_PRIVATE)
                .edit().putInt("idioma", idioma).apply();
        // Remonta a tela na lingua nova sem perder os achados.
        todosGuardados = new ArrayList<>(todos);
        filtrosGuardados = new int[]{filtroTipo.getSelectedItemPosition(),
                filtroOrigem.getSelectedItemPosition(), ordenar.getSelectedItemPosition()};
        buscaGuardada = busca.getText().toString();
        recreate();
    }

    Spinner spinner(String[] itens) {
        Spinner s = new Spinner(this);
        ArrayAdapter<String> ad = new ArrayAdapter<>(this, android.R.layout.simple_spinner_item, itens);
        ad.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        s.setAdapter(ad);
        s.setBackground(fundo(COR_CARD, 10));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(44), 1);
        lp.setMargins(dp(3), dp(4), dp(3), dp(4));
        s.setLayoutParams(lp);
        s.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            public void onItemSelected(AdapterView<?> p, View v, int pos, long id) { aplicarFiltros(); }
            public void onNothingSelected(AdapterView<?> p) {}
        });
        return s;
    }

    void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_LONG).show(); }

    void abrirApp(String pacote, String seNao) {
        Intent i = getPackageManager().getLaunchIntentForPackage(pacote);
        if (i != null) startActivity(i); else toast(seNao);
    }

    void pedirPermissoesMidia() {
        List<String> pedir = new ArrayList<>();
        if (Build.VERSION.SDK_INT >= 33) {
            for (String p : new String[]{Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO, Manifest.permission.READ_MEDIA_AUDIO})
                if (checkSelfPermission(p) != PackageManager.PERMISSION_GRANTED) pedir.add(p);
        } else if (checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
            pedir.add(Manifest.permission.READ_EXTERNAL_STORAGE);
        }
        if (!pedir.isEmpty()) requestPermissions(pedir.toArray(new String[0]), 10);
    }

    boolean temTodosArquivos() {
        return Build.VERSION.SDK_INT < 30 || Environment.isExternalStorageManager();
    }

    void pedirTodosArquivos() {
        if (temTodosArquivos()) { toast(tr("Já está liberado: o programa enxerga todas as pastas.", "Already allowed: the app can see all folders.", "Ya está permitido: el programa ve todas las carpetas.")); return; }
        new AlertDialog.Builder(this)
                .setTitle(tr("Permissão de todos os arquivos", "All files permission", "Permiso de todos los archivos"))
                .setMessage(tr("Sem ela, a busca profunda só enxerga parte das pastas. Com ela, o programa lê as pastas escondidas e cópias de outros aplicativos.\n\nNada sai do celular: sem internet, sem conta. Você pode desligar depois nas configurações.", "Without it, deep search only sees some folders. With it, the app reads hidden folders and copies from other apps.\n\nNothing leaves your phone: no internet, no account. You can turn it off later in settings.", "Sin él, la búsqueda profunda solo ve parte de las carpetas. Con él, el programa lee carpetas ocultas y copias de otras aplicaciones.\n\nNada sale del celular: sin internet, sin cuenta. Puedes desactivarlo después en ajustes."))
                .setPositiveButton(tr("Abrir configuração", "Open settings", "Abrir ajustes"),
                        (d, w) -> abrirConfiguracaoTodosArquivos())
                .setNegativeButton(tr("Agora não", "Not now", "Ahora no"), null).show();
    }

    void abrirConfiguracaoTodosArquivos() {
        try {
            Intent i = new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                    Uri.parse("package:" + getPackageName()));
            startActivity(i);
        } catch (Exception e) {
            try { startActivity(new Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)); }
            catch (Exception e2) { toast(tr("Não consegui abrir a configuração.", "Could not open settings.", "No pude abrir los ajustes.")); }
        }
    }

    // ---------- varredura ----------
    void iniciarVarredura(boolean profunda) {
        if (varrendo || apagando) return;
        pedirPermissoesMidia();
        cancelado = false; varrendo = true; arquivosOlhados = 0;
        todos.clear(); vistos.clear(); visiveis.clear();
        adaptador.notifyDataSetChanged(); atualizarResumo();
        progresso.setVisibility(View.VISIBLE); progresso.setIndeterminate(true);
        btnParar.setVisibility(View.VISIBLE);
        ScrollView rOp = (ScrollView) painelOpcoes.getTag();
        rOp.setVisibility(View.GONE);
        btnOpcoes.setText(tr("Opções e filtros ▼", "Options and filters ▼", "Opciones y filtros ▼"));
        atualizarVazio();
        status.setText(profunda ? tr("Busca profunda andando pasta por pasta...", "Deep search going folder by folder...", "Búsqueda profunda carpeta por carpeta...") : tr("Busca rápida andando...", "Quick search running...", "Búsqueda rápida en marcha..."));
        if (profunda && !temTodosArquivos())
            toast(tr("Sem a permissão de todos os arquivos, a profunda enxerga menos pastas.", "Without all-files permission, deep search sees fewer folders.", "Sin el permiso de todos los archivos, la profunda ve menos carpetas."));
        exec.execute(() -> {
            try {
                buscarLixeiraMediaStore();
                if (profunda) varrerPastas(raizes(), 40);
                else varrerPastas(pastasConhecidas(), 6);
            } catch (Exception e) { /* segue com o que achou */ }
            ui.post(() -> {
                varrendo = false;
                progresso.setVisibility(View.GONE);
                btnParar.setVisibility(View.GONE);
                status.setText(cancelado ? tr("Busca parada. Mostrando o que achou até aqui.", "Search stopped. Showing what was found so far.", "Búsqueda parada. Mostrando lo encontrado hasta aquí.")
                        : tr("Busca terminada. Olhei ", "Search finished. I looked at ", "Búsqueda terminada. Miré ") + arquivosOlhados + tr(" arquivos.", " files.", " archivos."));
                aplicarFiltros();
            });
        });
    }

    List<File> raizes() {
        List<File> r = new ArrayList<>();
        File ext = Environment.getExternalStorageDirectory();
        if (ext != null) r.add(ext);
        File storage = new File("/storage");
        File[] filhos = storage.listFiles();
        if (filhos != null) for (File f : filhos) {
            String n = f.getName().toLowerCase(Locale.ROOT);
            if (f.isDirectory() && !n.equals("emulated") && !n.equals("self")) r.add(f);
        }
        return r;
    }

    List<File> pastasConhecidas() {
        File ext = Environment.getExternalStorageDirectory();
        String[] nomes = {"DCIM/.thumbnails", "Pictures/.thumbnails", ".thumbnails",
                "Android/media/com.whatsapp/WhatsApp/Media", "WhatsApp/Media",
                "Android/media/org.telegram.messenger/Telegram", "Telegram",
                "Pictures/Instagram", "DCIM", "Pictures", "Download", "Movies", "Music",
                "LOST.DIR", ".Trash", ".trash"};
        List<File> r = new ArrayList<>();
        for (String n : nomes) { File f = new File(ext, n); if (f.exists()) r.add(f); }
        return r;
    }

    void buscarLixeiraMediaStore() {
        if (Build.VERSION.SDK_INT < 30) return;
        Uri[] colecoes = {MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI};
        String[] tipos = {"Foto", "Vídeo", "Áudio"};
        for (int c = 0; c < colecoes.length && !cancelado; c++) {
            try {
                Bundle args = new Bundle();
                args.putInt(MediaStore.QUERY_ARG_MATCH_TRASHED, MediaStore.MATCH_ONLY);
                String[] colunas = {MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DISPLAY_NAME,
                        MediaStore.MediaColumns.SIZE, MediaStore.MediaColumns.DATE_MODIFIED,
                        MediaStore.MediaColumns.MIME_TYPE, MediaStore.MediaColumns.RELATIVE_PATH};
                try (Cursor cur = getContentResolver().query(colecoes[c], colunas, args, null)) {
                    if (cur == null) continue;
                    while (cur.moveToNext() && !cancelado) {
                        Achado a = new Achado();
                        long id = cur.getLong(0);
                        a.nome = cur.getString(1) == null ? tr("sem-nome", "unnamed", "sin-nombre") : cur.getString(1);
                        a.tamanho = cur.getLong(2);
                        a.data = cur.getLong(3) * 1000L;
                        a.mime = cur.getString(4);
                        String rel = cur.getString(5);
                        a.caminho = (rel == null ? "" : rel) + a.nome;
                        a.origem = "Lixeira"; a.tipo = tipos[c];
                        a.uri = ContentUris.withAppendedId(colecoes[c], id);
                        adicionar(a);
                    }
                }
            } catch (Exception e) { /* sem permissao de midia, segue */ }
        }
    }

    void varrerPastas(List<File> raizes, int profundidadeMax) {
        Set<String> pastasNomedia = new HashSet<>();
        for (File r : raizes) {
            File anc = r.isDirectory() ? r : r.getParentFile();
            while (anc != null) {
                if (new File(anc, ".nomedia").exists()) pastasNomedia.add(anc.getAbsolutePath());
                if (anc.getAbsolutePath().equals(Environment.getExternalStorageDirectory().getAbsolutePath())) break;
                anc = anc.getParentFile();
            }
            caminhar(r, 0, profundidadeMax, pastasNomedia);
        }
    }

    void caminhar(File f, int nivel, int max, Set<String> nomedia) {
        if (cancelado || f == null || nivel > max) return;
        String caminho = f.getAbsolutePath();
        String baixo = caminho.toLowerCase(Locale.ROOT);
        if (baixo.contains("/recuperadas") || baixo.contains("/recovered") || baixo.contains("/recuperados") || baixo.endsWith("/android/data/" + getPackageName())) return;
        if (f.isDirectory()) {
            if (new File(f, ".nomedia").exists()) nomedia.add(caminho);
            File[] filhos = f.listFiles();
            if (filhos == null) return;
            for (File filho : filhos) caminhar(filho, nivel + 1, max, nomedia);
            return;
        }
        arquivosOlhados++;
        if (arquivosOlhados % 400 == 0) {
            int n = arquivosOlhados;
            int ach;
            synchronized (this) { ach = todos.size(); }
            ui.post(() -> { if (varrendo) status.setText(tr("Olhando arquivos... ", "Looking at files... ", "Mirando archivos... ") + n + tr(" olhados, ", " looked at, ", " mirados, ") + ach + tr(" achados. Pode rolar a grade.", " found. You can scroll the grid.", " encontrados. Puedes desplazar la cuadrícula.")); });
        }
        examinarArquivo(f, baixo, nomedia);
    }

    String extensao(String nome) {
        int p = nome.lastIndexOf('.');
        return p >= 0 && p < nome.length() - 1 ? nome.substring(p + 1).toLowerCase(Locale.ROOT) : "";
    }
    String tipoPorExt(String ext) {
        if (EXT_FOTO.contains(ext)) return "Foto";
        if (EXT_VIDEO.contains(ext)) return "Vídeo";
        if (EXT_AUDIO.contains(ext)) return "Áudio";
        return null;
    }
    String mimePorExt(String ext) {
        switch (ext) {
            case "jpg": case "jpeg": return "image/jpeg";
            case "png": return "image/png";
            case "gif": return "image/gif";
            case "webp": return "image/webp";
            case "heic": return "image/heic";
            case "heif": return "image/heif";
            case "mp4": case "m4v": return "video/mp4";
            case "mov": return "video/quicktime";
            case "mkv": return "video/x-matroska";
            case "webm": return "video/webm";
            case "mp3": return "audio/mpeg";
            case "m4a": return "audio/mp4";
            case "ogg": case "opus": return "audio/ogg";
            case "wav": return "audio/wav";
            case "flac": return "audio/flac";
            default: return "application/octet-stream";
        }
    }

    // Assinatura real do arquivo (nao confia so na extensao).
    String tipoPorAssinatura(File f) {
        try (FileInputStream in = new FileInputStream(f)) {
            byte[] h = new byte[16];
            int n = in.read(h);
            if (n < 4) return null;
            if ((h[0] & 0xFF) == 0xFF && (h[1] & 0xFF) == 0xD8 && (h[2] & 0xFF) == 0xFF) return "Foto";
            if ((h[0] & 0xFF) == 0x89 && h[1] == 'P' && h[2] == 'N' && h[3] == 'G') return "Foto";
            if (h[0] == 'G' && h[1] == 'I' && h[2] == 'F') return "Foto";
            if (h[0] == 'R' && h[1] == 'I' && h[2] == 'F' && h[3] == 'F' && n >= 12
                    && h[8] == 'W' && h[9] == 'E' && h[10] == 'B' && h[11] == 'P') return "Foto";
            if (h[0] == 'R' && h[1] == 'I' && h[2] == 'F' && h[3] == 'F' && n >= 12
                    && h[8] == 'W' && h[9] == 'A' && h[10] == 'V') return "Áudio";
            if (n >= 8 && h[4] == 'f' && h[5] == 't' && h[6] == 'y' && h[7] == 'p') return "Vídeo";
            if (h[0] == 'I' && h[1] == 'D' && h[2] == '3') return "Áudio";
            if ((h[0] & 0xFF) == 0xFF && (h[1] & 0xE0) == 0xE0) return "Áudio";
            if (h[0] == 'O' && h[1] == 'g' && h[2] == 'g' && h[3] == 'S') return "Áudio";
            if (h[0] == 'f' && h[1] == 'L' && h[2] == 'a' && h[3] == 'C') return "Áudio";
        } catch (Exception e) { return null; }
        return null;
    }

    void examinarArquivo(File f, String baixo, Set<String> nomedia) {
        long tam = f.length();
        if (tam < 1024) return;
        String nome = f.getName();
        String ext = extensao(nome);
        String tipo = tipoPorExt(ext);
        boolean miniatura = baixo.contains("/.thumbnails/") || nome.toLowerCase(Locale.ROOT).startsWith(".thumbdata")
                || baixo.contains("/.thumbcache") || baixo.contains("blobcache");
        boolean lixeira = baixo.contains("/.trash") || baixo.contains("/trash/") || baixo.contains("/.recycle")
                || baixo.contains("/recyclebin") || baixo.contains("/.trashed-");
        boolean copiaApp = baixo.contains("whatsapp") || baixo.contains("telegram") || baixo.contains("instagram")
                || baixo.contains("messenger") || baixo.contains("/signal/") || baixo.contains("facebook");
        boolean escondida = false;
        File pai = f.getParentFile();
        while (pai != null) {
            if (nomedia.contains(pai.getAbsolutePath())) { escondida = true; break; }
            if (pai.getAbsolutePath().equals(Environment.getExternalStorageDirectory().getAbsolutePath())) break;
            pai = pai.getParentFile();
        }
        boolean orfa = baixo.contains("/lost.dir/") || ext.isEmpty() || tipo == null;

        if (tipo == null) tipo = tipoPorAssinatura(f);

        // Arquivo conteiner (thumbdata, .dat, sem extensao grande): procura foto embutida.
        if ((miniatura || ext.equals("dat") || ext.equals("bin") || ext.isEmpty()) && tam > 20000 && tam <= 80L * 1024 * 1024) {
            int achou = escavarJpegs(f);
            if (achou > 0) return;
        }
        if (tipo == null) return;
        // Foto normal na galeria nao e achado; so entra se for copia sobrevivente.
        if (!miniatura && !lixeira && !copiaApp && !escondida && !orfa) return;
        Achado a = new Achado();
        a.nome = nome; a.caminho = f.getAbsolutePath(); a.tamanho = tam;
        a.data = f.lastModified(); a.tipo = tipo; a.mime = mimePorExt(ext);
        a.origem = lixeira ? "Lixeira" : miniatura ? "Miniatura" : copiaApp ? "Cópia de app"
                : escondida ? "Escondida" : "Órfã";
        adicionar(a);
    }

    // Procura JPEG completo dentro de arquivo acessivel.
    // 1.7: limite alto por conteiner (antes 300: o resto nao era listado,
    // nao era selecionado, nao era apagado e voltava na busca seguinte) e
    // fim do JPEG lido pelos segmentos, nao pelo primeiro FFD9 (miniatura
    // EXIF dentro da foto encerrava a faixa antes da hora e a cauda da
    // foto continuava escavavel depois do Apagar pra sempre).
    int escavarJpegs(File f) {
        List<long[]> faixas = acharJpegsEmbutidos(f, 30000);
        int achou = 0;
        for (long[] faixa : faixas) {
            Achado a = new Achado();
            a.nome = tr("foto-escondida-", "hidden-photo-", "foto-oculta-") + (achou + 1) + ".jpg";
            a.caminho = f.getAbsolutePath();
            a.offset = faixa[0]; a.comprimento = faixa[1]; a.tamanho = faixa[1];
            a.data = f.lastModified(); a.tipo = "Foto"; a.mime = "image/jpeg";
            a.origem = f.getName().toLowerCase(Locale.ROOT).contains("thumb") ? "Miniatura" : "Órfã";
            adicionar(a); achou++;
        }
        return achou;
    }

    // Faixas [inicio, comprimento] de cada JPEG embutido no conteiner.
    List<long[]> acharJpegsEmbutidos(File f, int limite) {
        List<long[]> faixas = new ArrayList<>();
        try (RandomAccessFile raf = new RandomAccessFile(f, "r")) {
            long tam = raf.length();
            byte[] buf = new byte[65536];
            long pos = 0;
            int anterior = -1, anterior2 = -1, anterior3 = -1;
            while (pos < tam && !cancelado && faixas.size() < limite) {
                raf.seek(pos);
                int n = raf.read(buf);
                if (n <= 0) break;
                boolean pulou = false;
                for (int i = 0; i < n && faixas.size() < limite; i++) {
                    int b = buf[i] & 0xFF;
                    long aqui = pos + i;
                    // SOI de verdade: FF D8 FF seguido de marcador valido (E0-EF, DB, C0, C2).
                    if (anterior3 == 0xFF && anterior2 == 0xD8 && anterior == 0xFF
                            && ((b >= 0xE0 && b <= 0xEF) || b == 0xDB || b == 0xC0 || b == 0xC2)) {
                        long inicio = aqui - 3;
                        long fim = fimDoJpeg(raf, inicio, tam);
                        if (fim > inicio) {
                            if (fim - inicio >= 3000) faixas.add(new long[]{inicio, fim - inicio});
                            // Pula o interior inteiro: miniatura EXIF dentro da
                            // foto nao vira item separado nem sobra pra depois.
                            pos = fim;
                            anterior = anterior2 = anterior3 = -1;
                            pulou = true;
                            break;
                        }
                    }
                    anterior3 = anterior2; anterior2 = anterior; anterior = b;
                }
                if (!pulou) pos += n;
            }
        } catch (Exception e) { return faixas; }
        return faixas;
    }

    // Fim (exclusivo) do JPEG que comeca em inicio, lendo os segmentos:
    // pula APPn/DQT/SOF pelo comprimento declarado (a miniatura EXIF fica
    // dentro do APP1 e nao encerra a foto) e, depois do SOS, varre os
    // dados respeitando FF00 e marcadores de reinicio ate o FFD9 final.
    // Se a estrutura nao fechar, cai pra busca simples do primeiro FFD9.
    long fimDoJpeg(RandomAccessFile raf, long inicio, long tam) {
        try {
            long p = inicio + 2;
            while (p + 4 <= tam) {
                raf.seek(p);
                if (raf.read() != 0xFF) break;
                int marcador = raf.read();
                if (marcador < 0) break;
                if (marcador == 0xD9) return p + 2;
                if (marcador == 0x01 || (marcador >= 0xD0 && marcador <= 0xD7)) { p += 2; continue; }
                if (marcador == 0x00 || marcador == 0xD8 || marcador == 0xFF) break;
                int hi = raf.read(), lo = raf.read();
                if (hi < 0 || lo < 0) break;
                int comp = (hi << 8) | lo;
                if (comp < 2 || p + 2 + comp > tam) break;
                if (marcador != 0xDA) { p = p + 2 + comp; continue; }
                // SOS: dados comprimidos ate o proximo marcador de verdade.
                long q = p + 2 + comp;
                byte[] buf = new byte[65536];
                long pos = q;
                int anterior = -1;
                boolean achouMarcador = false;
                while (pos < tam && !achouMarcador) {
                    raf.seek(pos);
                    int n = raf.read(buf);
                    if (n <= 0) break;
                    for (int i = 0; i < n; i++) {
                        int b = buf[i] & 0xFF;
                        long aqui = pos + i;
                        if (anterior == 0xFF && b != 0x00 && b != 0xFF
                                && !(b >= 0xD0 && b <= 0xD7)) {
                            if (b == 0xD9) return aqui + 1;
                            p = aqui - 1; // outro segmento (JPEG progressivo)
                            achouMarcador = true;
                            break;
                        }
                        anterior = b;
                    }
                    pos += n;
                }
                if (!achouMarcador) break;
            }
        } catch (Exception e) { /* cai pra busca simples */ }
        // Busca simples: primeiro FFD9 depois do comeco (limite de 10 MB).
        try {
            byte[] buf = new byte[65536];
            long pos = inicio + 3;
            long limitePos = Math.min(tam, inicio + 10L * 1024 * 1024);
            int anterior = -1;
            while (pos < limitePos) {
                raf.seek(pos);
                int n = raf.read(buf, 0, (int) Math.min(buf.length, limitePos - pos));
                if (n <= 0) break;
                for (int i = 0; i < n; i++) {
                    int b = buf[i] & 0xFF;
                    if (anterior == 0xFF && b == 0xD9) return pos + i + 1;
                    anterior = b;
                }
                pos += n;
            }
        } catch (Exception e) { /* sem fim */ }
        return -1;
    }

    synchronized void adicionar(Achado a) {
        if (!vistos.add(a.chave())) return;
        todos.add(a);
        agendarAplicarFiltros(800);
    }

    // Atualiza a grade em lotes: no maximo uma vez a cada intervalo,
    // pra varredura nao inundar a thread principal.
    void agendarAplicarFiltros(long intervaloMs) {
        synchronized (this) {
            if (atualizacaoAgendada) return;
            atualizacaoAgendada = true;
        }
        long espera = Math.max(0, ultimaAtualizacaoTela + intervaloMs - System.currentTimeMillis());
        ui.postDelayed(() -> {
            synchronized (MainActivity.this) { atualizacaoAgendada = false; }
            ultimaAtualizacaoTela = System.currentTimeMillis();
            aplicarFiltros();
        }, espera);
    }

    // ---------- filtros / grade ----------
    void aplicarFiltros() {
        if (filtroTipo == null) return;
        int posTipo = filtroTipo.getSelectedItemPosition();
        int posOrigem = filtroOrigem.getSelectedItemPosition();
        int posOrdem = ordenar.getSelectedItemPosition();
        String ft = posTipo == 1 ? "Foto" : posTipo == 2 ? "Vídeo" : posTipo == 3 ? "Áudio" : null;
        String fo = posOrigem >= 1 && posOrigem <= ORIGENS.length ? ORIGENS[posOrigem - 1] : null;
        String q = busca.getText().toString().trim().toLowerCase(Locale.ROOT);
        List<Achado> copia;
        synchronized (this) { copia = new ArrayList<>(todos); }
        visiveis.clear();
        for (Achado a : copia) {
            if (ft != null && !a.tipo.equals(ft)) continue;
            if (fo != null && !a.origem.equals(fo)) continue;
            if (!q.isEmpty() && !a.nome.toLowerCase(Locale.ROOT).contains(q)
                    && !a.caminho.toLowerCase(Locale.ROOT).contains(q)) continue;
            visiveis.add(a);
        }
        Comparator<Achado> cmp;
        switch (posOrdem) {
            case 1: cmp = Comparator.comparingLong(a -> a.data); break;
            case 2: cmp = (x, y) -> Long.compare(y.tamanho, x.tamanho); break;
            case 3: cmp = Comparator.comparingLong(a -> a.tamanho); break;
            case 4: cmp = Comparator.comparing(a -> a.nome.toLowerCase(Locale.ROOT)); break;
            default: cmp = (x, y) -> Long.compare(y.data, x.data);
        }
        Collections.sort(visiveis, cmp);
        // Grade virtualizada: notify so redesenha as celulas visiveis.
        adaptador.notifyDataSetChanged();
        atualizarResumo();
    }

    // Texto "Nenhum achado ainda": so aparece sem achados, com o painel
    // de opcoes FECHADO e com altura suficiente pras duas linhas inteiras.
    // Com o painel aberto a area da grade encolhe e o texto ficava cortado
    // atras dos botoes Recuperar/Apagar (1.8); escondido, nunca corta.
    void atualizarVazio() {
        if (vazio == null) return;
        boolean painelAberto = painelOpcoes != null
                && painelOpcoes.getTag() instanceof View
                && ((View) painelOpcoes.getTag()).getVisibility() == View.VISIBLE;
        int alturaArea = areaGrade != null ? areaGrade.getHeight() : 0;
        int alturaMinima = vazio.getLineHeight() * 2 + dp(16);
        boolean semEspaco = alturaArea > 0 && alturaArea < alturaMinima;
        vazio.setVisibility(visiveis.isEmpty() && !painelAberto && !semEspaco
                ? View.VISIBLE : View.GONE);
    }

    void atualizarResumo() {
        int sel = 0; long bytes = 0; int total;
        List<Achado> copia;
        synchronized (this) { copia = new ArrayList<>(todos); total = todos.size(); }
        for (Achado a : copia) if (a.selecionado) { sel++; bytes += a.tamanho; }
        atualizarVazio();
        if (regua != null) regua.atualizarVisibilidade();
        resumo.setText(total + tr(" achados · ", " found · ", " encontrados · ") + visiveis.size()
                + tr(" na tela · ", " on screen · ", " en pantalla · ")
                + sel + tr(" selecionados (", " selected (", " seleccionados (") + tamanhoLegivel(bytes) + ")");
        if (btnRecuperar != null) {
            boolean ativo = sel > 0 && !apagando && !recuperando;
            btnRecuperar.setEnabled(ativo);
            btnRecuperar.setText(sel > 0
                    ? tr("Recuperar ", "Recover ", "Recuperar ") + sel
                            + (sel == 1 ? tr(" selecionado", " selected", " seleccionado")
                                        : tr(" selecionados", " selected", " seleccionados"))
                            + " (" + tamanhoLegivel(bytes) + ")"
                    : tr("Recuperar selecionadas", "Recover selected", "Recuperar seleccionados"));
            btnRecuperar.setTextColor(ativo ? Color.WHITE : COR_SUAVE);
            btnRecuperar.setBackground(fundo(ativo ? COR_VERDE : COR_CARD, 14));
        }
        if (btnApagar != null) {
            boolean ativo = sel > 0 && !apagando && !recuperando;
            btnApagar.setEnabled(ativo);
            btnApagar.setText(sel > 0 ? tr("Apagar pra sempre (", "Delete forever (", "Borrar para siempre (") + sel + ")" : tr("Apagar pra sempre", "Delete forever", "Borrar para siempre"));
            btnApagar.setTextColor(ativo ? Color.WHITE : COR_SUAVE);
            btnApagar.setBackground(fundo(ativo ? 0xFFB91C1C : COR_CARD, 14));
        }
    }

    static String tamanhoLegivel(long b) {
        if (b < 1024) return b + " B";
        if (b < 1024 * 1024) return String.format(Locale.ROOT, "%.0f KB", b / 1024.0);
        if (b < 1024L * 1024 * 1024) return String.format(Locale.ROOT, "%.1f MB", b / 1048576.0);
        return String.format(Locale.ROOT, "%.2f GB", b / 1073741824.0);
    }
    String dataLegivel(long ms) {
        return ms <= 0 ? tr("sem data", "no date", "sin fecha") : DateFormat.format(idioma == 1 ? "MM/dd/yyyy HH:mm" : "dd/MM/yyyy HH:mm", ms).toString();
    }

    // Decodifica miniatura reduzida. SO chamar fora da thread principal
    // (grade usa carregarMiniaturaAsync; duplicadas ja rodam em segundo plano).
    Bitmap miniatura(Achado a, int alvo) {
        String chaveCache = a.chave() + "@" + alvo;
        Bitmap pronto = cacheMini.get(chaveCache);
        if (pronto != null) return pronto;
        try {
            Bitmap bm = null;
            if (a.tipo.equals("Foto")) {
                BitmapFactory.Options o = new BitmapFactory.Options();
                o.inJustDecodeBounds = true;
                decodificar(a, o);
                if (o.outWidth <= 0 || o.outHeight <= 0) return null;
                o.inSampleSize = 1;
                while (o.outWidth / o.inSampleSize > alvo * 2 || o.outHeight / o.inSampleSize > alvo * 2) o.inSampleSize *= 2;
                o.inJustDecodeBounds = false;
                o.inPreferredConfig = Bitmap.Config.RGB_565;
                bm = decodificar(a, o);
            } else if (a.tipo.equals("Vídeo") && a.offset < 0) {
                MediaMetadataRetriever r = new MediaMetadataRetriever();
                try {
                    if (a.uri != null) r.setDataSource(this, a.uri); else r.setDataSource(a.caminho);
                    Bitmap quadro = r.getFrameAtTime(1000000);
                    if (quadro != null) {
                        int larg = Math.max(1, alvo);
                        int alt = Math.max(1, quadro.getHeight() * larg / Math.max(1, quadro.getWidth()));
                        bm = Bitmap.createScaledBitmap(quadro, larg, alt, true);
                        if (bm != quadro) quadro.recycle();
                    }
                } finally { try { r.release(); } catch (Exception e) {} }
            }
            if (bm != null && alvo <= 200) cacheMini.put(chaveCache, bm);
            return bm;
        } catch (Exception e) { return null; }
    }

    // Grade: mostra placeholder, decodifica em segundo plano e so aplica
    // se a celula ainda estiver mostrando o mesmo achado (celula reaproveitada).
    void carregarMiniaturaAsync(ImageView img, Achado a) {
        String chave = a.chave() + "@180";
        img.setTag(chave);
        Bitmap pronto = cacheMini.get(chave);
        if (pronto != null) { img.setImageBitmap(pronto); return; }
        img.setImageResource(android.R.drawable.ic_menu_gallery);
        if (!miniEmAndamento.add(chave)) return;
        execMini.execute(() -> {
            Bitmap bm = miniatura(a, 180);
            miniEmAndamento.remove(chave);
            if (bm == null) return;
            ui.post(() -> { if (chave.equals(img.getTag())) img.setImageBitmap(bm); });
        });
    }

    Bitmap decodificar(Achado a, BitmapFactory.Options o) throws Exception {
        if (a.offset >= 0) {
            try (RandomAccessFile raf = new RandomAccessFile(a.caminho, "r")) {
                byte[] dados = new byte[(int) Math.min(a.comprimento, 20L * 1024 * 1024)];
                raf.seek(a.offset); raf.readFully(dados);
                return BitmapFactory.decodeByteArray(dados, 0, dados.length, o);
            }
        }
        if (a.uri != null) {
            try (InputStream in = getContentResolver().openInputStream(a.uri)) {
                return BitmapFactory.decodeStream(in, null, o);
            }
        }
        return BitmapFactory.decodeFile(a.caminho, o);
    }

    static class Celula {
        LinearLayout raiz; ImageView img; TextView selo, nome, detalhe, data; CheckBox cb;
    }


    // Barra de rolagem lateral grande e arrastavel: o dedo pega a regua
    // e desce ate o fim de uma vez. Mostra bolha com data e posicao.
    class ReguaRolagem extends View {
        final Paint tintaTrilho = new Paint(Paint.ANTI_ALIAS_FLAG);
        final Paint tintaPega = new Paint(Paint.ANTI_ALIAS_FLAG);
        float fracao = 0f;          // 0 = topo, 1 = fim
        float fracaoVisivel = 1f;   // quanto da lista cabe na tela
        boolean arrastando = false;
        ReguaRolagem() {
            super(MainActivity.this);
            tintaTrilho.setColor(0xFF24314F);
            tintaPega.setColor(0xFF2FBF8F);
            setVisibility(View.GONE);
            setContentDescription(tr("Régua de rolagem: arraste para descer rápido", "Scroll ruler: drag to go down fast", "Regla de desplazamiento: arrastra para bajar rápido"));
        }
        void atualizarVisibilidade() {
            // So aparece quando ha bem mais do que cabe na tela.
            boolean mostrar = visiveis.size() > 36;
            if (mostrar) {
                int naTela = grade != null && grade.getChildCount() > 0 ? grade.getChildCount() : 12;
                fracaoVisivel = Math.min(1f, (float) naTela / visiveis.size());
            }
            setVisibility(mostrar ? View.VISIBLE : View.GONE);
            if (!mostrar && bolhaRegua != null) bolhaRegua.setVisibility(View.GONE);
            invalidate();
        }
        void sincronizar(int primeiro, int naTela, int total) {
            if (total <= 0 || naTela <= 0) return;
            fracaoVisivel = Math.min(1f, (float) naTela / total);
            if (!arrastando) {
                int maximo = Math.max(1, total - naTela);
                fracao = Math.min(1f, Math.max(0f, (float) primeiro / maximo));
            }
            invalidate();
        }
        int alturaPega() {
            int h = getHeight();
            // Teto de 40% da altura: sem sincronizar ainda, a pega nao
            // pode ocupar a regua inteira e travar o arrasto.
            return Math.min((int) (h * 0.40f), Math.max(dp(56), (int) (h * fracaoVisivel)));
        }
        float topoPega() {
            return fracao * Math.max(0, getHeight() - alturaPega());
        }
        @Override protected void onDraw(Canvas c) {
            super.onDraw(c);
            int w = getWidth(), h = getHeight();
            if (h <= 0) return;
            float cx = w / 2f;
            // Trilho
            c.drawRoundRect(new RectF(cx - dp(3), 0, cx + dp(3), h), dp(3), dp(3), tintaTrilho);
            // Pega grande, facil de agarrar com o dedo
            float topo = topoPega();
            tintaPega.setColor(arrastando ? 0xFF34D399 : 0xFF2FBF8F);
            c.drawRoundRect(new RectF(cx - dp(9), topo, cx + dp(9), topo + alturaPega()),
                    dp(9), dp(9), tintaPega);
            // Risquinhos na pega pra parecer regua
            Paint risco = new Paint(Paint.ANTI_ALIAS_FLAG);
            risco.setColor(0xFF0B3D2A); risco.setStrokeWidth(dp(2));
            float meio = topo + alturaPega() / 2f;
            for (int i = -1; i <= 1; i++)
                c.drawLine(cx - dp(5), meio + i * dp(7), cx + dp(5), meio + i * dp(7), risco);
        }
        void irPara(float y) {
            int h = getHeight(), pega = alturaPega();
            if (h <= pega || visiveis.isEmpty()) return;
            fracao = Math.min(1f, Math.max(0f, (y - pega / 2f) / (h - pega)));
            int total = visiveis.size();
            int naTela = Math.max(1, grade.getLastVisiblePosition() - grade.getFirstVisiblePosition() + 1);
            int maximo = Math.max(0, total - naTela);
            int pos = Math.round(fracao * maximo);
            // Pula direto pra posicao (sem rolagem infinita), alinhando a fileira.
            grade.setSelection(pos);
            if (bolhaRegua != null) {
                Achado a = visiveis.get(Math.min(pos, total - 1));
                bolhaRegua.setText(dataLegivel(a.data) + "  ·  " + (pos + 1) + tr(" de ", " of ", " de ") + total);
                bolhaRegua.setVisibility(View.VISIBLE);
            }
            invalidate();
        }
        @Override public boolean onTouchEvent(MotionEvent e) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    arrastando = true;
                    getParent().requestDisallowInterceptTouchEvent(true);
                    irPara(e.getY());
                    return true;
                case MotionEvent.ACTION_MOVE:
                    if (arrastando) irPara(e.getY());
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    arrastando = false;
                    if (bolhaRegua != null) bolhaRegua.setVisibility(View.GONE);
                    invalidate();
                    return true;
            }
            return super.onTouchEvent(e);
        }
    }

    class Adaptador extends BaseAdapter {
        public int getCount() { return visiveis.size(); }
        public Object getItem(int p) { return visiveis.get(p); }
        public long getItemId(int p) { return p; }
        public View getView(int pos, View convert, ViewGroup pai) {
            Achado a = visiveis.get(pos);
            Celula c;
            if (convert != null && convert.getTag() instanceof Celula) {
                c = (Celula) convert.getTag();
            } else {
                c = new Celula();
                c.raiz = new LinearLayout(MainActivity.this);
                c.raiz.setOrientation(LinearLayout.VERTICAL);
                c.raiz.setBackground(fundo(COR_CARD, 12));
                c.raiz.setPadding(dp(6), dp(6), dp(6), dp(6));
                c.img = new ImageView(MainActivity.this);
                c.img.setLayoutParams(new LinearLayout.LayoutParams(-1, dp(92)));
                c.img.setScaleType(ImageView.ScaleType.CENTER_CROP);
                c.img.setBackgroundColor(0xFF0A0F1C);
                c.raiz.addView(c.img);
                c.selo = texto("", 12, COR_SUAVE, true);
                c.raiz.addView(c.selo);
                c.nome = texto("", 12, COR_TEXTO, false);
                c.nome.setMaxLines(1); c.nome.setEllipsize(android.text.TextUtils.TruncateAt.END);
                c.raiz.addView(c.nome);
                c.detalhe = texto("", 11, COR_SUAVE, false);
                c.raiz.addView(c.detalhe);
                c.data = texto("", 11, COR_SUAVE, false);
                c.raiz.addView(c.data);
                c.cb = new CheckBox(MainActivity.this);
                c.cb.setText(tr("Selecionar", "Select", "Seleccionar"));
                c.cb.setTextColor(COR_TEXTO); c.cb.setTextSize(13);
                c.raiz.addView(c.cb);
                c.raiz.setTag(c);
            }
            carregarMiniaturaAsync(c.img, a);
            c.selo.setText(origemLegivel(a.origem) + (a.duplicada ? tr(" · duplicada", " · duplicate", " · duplicado") : ""));
            c.selo.setTextColor(a.origem.equals("Lixeira") ? COR_VERDE
                    : a.origem.equals("Miniatura") ? COR_AMBAR : COR_SUAVE);
            c.nome.setText(a.nome);
            c.detalhe.setText(tipoLegivel(a.tipo) + " · " + tamanhoLegivel(a.tamanho));
            c.data.setText(dataLegivel(a.data));
            c.cb.setOnCheckedChangeListener(null);
            c.cb.setChecked(a.selecionado);
            c.cb.setOnCheckedChangeListener((v, marcado) -> { a.selecionado = marcado; atualizarResumo(); });
            return c.raiz;
        }
    }

    void mostrarDetalhe(Achado a) {
        LinearLayout caixa = new LinearLayout(this);
        caixa.setOrientation(LinearLayout.VERTICAL);
        caixa.setPadding(dp(16), dp(10), dp(16), dp(6));
        ImageView img = new ImageView(this);
        img.setAdjustViewBounds(true);
        img.setMaxHeight(dp(360));
        img.setImageResource(android.R.drawable.ic_menu_gallery);
        caixa.addView(img);
        TextView info = texto(a.nome + "\n" + tr("Origem: ", "Origin: ", "Origen: ") + origemLegivel(a.origem) + " · " + tipoLegivel(a.tipo)
                + "\n" + tr("Arquivo: ", "File: ", "Archivo: ") + tamanhoLegivel(a.tamanho)
                + "\n" + tr("Data: ", "Date: ", "Fecha: ") + dataLegivel(a.data)
                + "\n" + tr("Onde estava: ", "Where it was: ", "Dónde estaba: ") + a.caminho, 14, 0xFF222222, false);
        caixa.addView(info);
        // Imagem grande e dimensoes fora da thread principal.
        execMini.execute(() -> {
            Bitmap bm = miniatura(a, 700);
            String dimensao = "";
            if (a.tipo.equals("Foto")) {
                try {
                    BitmapFactory.Options o = new BitmapFactory.Options();
                    o.inJustDecodeBounds = true;
                    decodificar(a, o);
                    if (o.outWidth > 0) dimensao = "\n" + tr("Tamanho da imagem: ", "Image size: ", "Tamaño de la imagen: ") + o.outWidth + " x " + o.outHeight;
                } catch (Exception e) {}
            }
            String dimFinal = dimensao;
            ui.post(() -> {
                if (bm != null) img.setImageBitmap(bm);
                if (!dimFinal.isEmpty()) info.setText(info.getText() + dimFinal);
            });
        });
        AlertDialog.Builder b = new AlertDialog.Builder(this)
                .setTitle(tr("Achado", "Found item", "Encontrado"))
                .setView(caixa)
                .setPositiveButton(a.selecionado ? tr("Desmarcar", "Unselect", "Desmarcar") : tr("Selecionar", "Select", "Seleccionar"), (d, w) -> {
                    a.selecionado = !a.selecionado;
                    adaptador.notifyDataSetChanged(); atualizarResumo();
                })
                .setNegativeButton(tr("Fechar", "Close", "Cerrar"), null);
        if (!a.tipo.equals("Foto") && a.offset < 0) {
            b.setNeutralButton(tr("Abrir", "Open", "Abrir"), (d, w) -> abrirAchado(a));
        }
        b.show();
    }

    void abrirAchado(Achado a) {
        try {
            Uri u = a.uri;
            if (u == null) u = Uri.fromFile(new File(a.caminho));
            Intent i = new Intent(Intent.ACTION_VIEW);
            i.setDataAndType(u, a.mime);
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(i);
        } catch (Exception e) { toast(tr("Não consegui abrir este arquivo.", "Could not open this file.", "No pude abrir este archivo.")); }
    }

    // ---------- duplicadas ----------
    void acharDuplicadas() {
        if (todos.isEmpty()) { toast(tr("Faça uma busca primeiro.", "Run a search first.", "Haz una búsqueda primero.")); return; }
        status.setText(tr("Comparando achados pra achar duplicada...", "Comparing found items to find duplicates...", "Comparando encontrados para buscar duplicados..."));
        progresso.setVisibility(View.VISIBLE); progresso.setIndeterminate(true);
        exec.execute(() -> {
            Map<String, List<Achado>> porHash = new HashMap<>();
            List<Achado> fotos = new ArrayList<>();
            for (Achado a : new ArrayList<>(todos)) {
                a.duplicada = false;
                String sha = sha256(a);
                if (sha != null) porHash.computeIfAbsent(sha, k -> new ArrayList<>()).add(a);
                if (a.tipo.equals("Foto")) { a.dhash = dhash(a); a.dhashOk = a.dhash != 0; fotos.add(a); }
            }
            int grupos = 0, extras = 0;
            for (List<Achado> g : porHash.values()) if (g.size() > 1) {
                grupos++;
                g.sort((x, y) -> Long.compare(y.tamanho, x.tamanho));
                for (int i = 1; i < g.size(); i++) { g.get(i).duplicada = true; extras++; }
            }
            // Parecidas por dHash (mesma foto em tamanho diferente).
            for (int i = 0; i < fotos.size(); i++) for (int j = i + 1; j < fotos.size(); j++) {
                Achado x = fotos.get(i), y = fotos.get(j);
                if (x.duplicada || y.duplicada || !x.dhashOk || !y.dhashOk) continue;
                if (Long.bitCount(x.dhash ^ y.dhash) <= 5) {
                    Achado menor = x.tamanho < y.tamanho ? x : y;
                    menor.duplicada = true; extras++;
                }
            }
            int gFinal = grupos, eFinal = extras;
            ui.post(() -> {
                progresso.setVisibility(View.GONE);
                status.setText(eFinal == 0 ? tr("Nenhuma duplicada entre os achados.", "No duplicates among the found items.", "Ningún duplicado entre los encontrados.")
                        : tr("Achei ", "Found ", "Encontré ") + eFinal + tr(" cópias duplicadas/parecidas (", " duplicate/similar copies (", " copias duplicadas/parecidas (") + gFinal + tr(" grupos idênticos). Elas estão marcadas na grade; a melhor cópia fica sem marca.", " identical groups). They are marked in the grid; the best copy stays unmarked.", " grupos idénticos). Están marcados en la cuadrícula; la mejor copia queda sin marca."));
                aplicarFiltros();
            });
        });
    }

    String sha256(Achado a) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] buf = new byte[65536];
            if (a.offset >= 0) {
                try (RandomAccessFile raf = new RandomAccessFile(a.caminho, "r")) {
                    raf.seek(a.offset);
                    long resta = a.comprimento;
                    while (resta > 0) {
                        int n = raf.read(buf, 0, (int) Math.min(buf.length, resta));
                        if (n <= 0) break;
                        md.update(buf, 0, n); resta -= n;
                    }
                }
            } else {
                InputStream in = a.uri != null ? getContentResolver().openInputStream(a.uri)
                        : new FileInputStream(a.caminho);
                try (InputStream fechar = in) {
                    int n; while ((n = fechar.read(buf)) > 0) md.update(buf, 0, n);
                }
            }
            StringBuilder sb = new StringBuilder();
            for (byte bb : md.digest()) sb.append(String.format(Locale.ROOT, "%02x", bb));
            a.sha = sb.toString();
            return a.sha;
        } catch (Exception e) { return null; }
    }

    long dhash(Achado a) {
        try {
            Bitmap bm = miniatura(a, 90);
            if (bm == null) return 0;
            Bitmap pequeno = Bitmap.createScaledBitmap(bm, 9, 8, true);
            long h = 0;
            for (int y = 0; y < 8; y++) for (int x = 0; x < 8; x++) {
                int p1 = pequeno.getPixel(x, y), p2 = pequeno.getPixel(x + 1, y);
                int g1 = (Color.red(p1) + Color.green(p1) + Color.blue(p1)) / 3;
                int g2 = (Color.red(p2) + Color.green(p2) + Color.blue(p2)) / 3;
                h = (h << 1) | (g1 > g2 ? 1 : 0);
            }
            return h;
        } catch (Exception e) { return 0; }
    }


    // Barra de progresso determinada com contador X de Y e porcentagem,
    // atualizada DURANTE apagar/recuperar (nao so no final). Chamadas da
    // thread de trabalho sao limitadas a ~10x/s pra nao travar a tela com
    // dezenas de milhares de itens; o ultimo item sempre atualiza.
    volatile long ultimoProgressoMs;
    void mostrarProgresso(String verbo, int feito, int total) {
        long agora = System.currentTimeMillis();
        if (feito > 0 && feito < total && agora - ultimoProgressoMs < 100) return;
        ultimoProgressoMs = agora;
        int pct = total <= 0 ? 100 : (int) (feito * 100L / total);
        ui.post(() -> {
            progresso.setIndeterminate(false);
            progresso.setMax(Math.max(1, total));
            progresso.setProgress(feito);
            progresso.setVisibility(View.VISIBLE);
            status.setText(verbo + " " + feito + tr(" de ", " of ", " de ") + total + " (" + pct + "%)...");
        });
    }

    // ---------- recuperar ----------
    void recuperarSelecionadas() {
        if (apagando || recuperando || varrendo) return;
        List<Achado> sel = new ArrayList<>();
        for (Achado a : todos) if (a.selecionado) sel.add(a);
        if (sel.isEmpty()) { toast(tr("Marque pelo menos um achado pra recuperar.", "Select at least one found item to recover.", "Marca al menos un encontrado para recuperar.")); return; }
        recuperando = true;
        atualizarResumo();
        ultimoProgressoMs = 0;
        mostrarProgresso(tr("Recuperando", "Recovering", "Recuperando"), 0, sel.size());
        exec.execute(() -> {
            int ok = 0, falhou = 0, feito = 0;
            for (Achado a : sel) {
                if (copiarParaRecuperadas(a)) ok++; else falhou++;
                feito++;
                mostrarProgresso(tr("Recuperando", "Recovering", "Recuperando"), feito, sel.size());
            }
            int okF = ok, falhouF = falhou;
            ui.post(() -> {
                recuperando = false;
                progresso.setVisibility(View.GONE);
                atualizarResumo();
                status.setText(tr("Pronto: ", "Done: ", "Listo: ") + okF + tr(" copiados pra pasta ", " copied to the ", " copiados a la carpeta ") + pastaRecuperadas()
                        + (falhouF > 0 ? ", " + falhouF + tr(" não deram certo.", " failed.", " fallaron.") : ".")
                        + tr(" O original continua onde estava.", " The original stays where it was.", " El original sigue donde estaba."));
                toast(okF + tr(" recuperados. Veja na galeria, álbum ", " recovered. See in the gallery, album ", " recuperados. Mira en la galería, álbum ") + pastaRecuperadas() + ".");
            });
        });
    }


    // ---------- apagar pra sempre ----------
    void confirmarApagarPraSempre() {
        if (apagando || recuperando || varrendo) { toast(varrendo ? tr("Espere a busca terminar.", "Wait for the search to finish.", "Espera a que termine la búsqueda.") : recuperando ? tr("Já estou recuperando.", "Already recovering.", "Ya estoy recuperando.") : tr("Já estou apagando.", "Already deleting.", "Ya estoy borrando.")); return; }
        List<Achado> sel = new ArrayList<>();
        long bytes = 0;
        Map<String, Integer> porOrigem = new HashMap<>();
        for (Achado a : todos) if (a.selecionado) {
            sel.add(a); bytes += a.tamanho;
            porOrigem.merge(a.origem, 1, Integer::sum);
        }
        if (sel.isEmpty()) { toast(tr("Marque pelo menos um achado pra apagar.", "Select at least one found item to delete.", "Marca al menos un encontrado para borrar.")); return; }
        StringBuilder detalhe = new StringBuilder();
        for (String origem : ORIGENS) {
            Integer n = porOrigem.get(origem);
            if (n != null) detalhe.append("\n• ").append(origemLegivel(origem)).append(": ").append(n);
        }
        // Conteiner de miniaturas (thumbdata/.dat): se a maioria das fotos
        // escondidas dele foi selecionada, o arquivo inteiro e sobrescrito
        // e apagado, pra nenhuma foto dele voltar na busca seguinte.
        Map<String, int[]> conteineres = mapaConteineres(todos);
        Set<String> inteiros = conteineresParaApagarInteiros(conteineres);
        int extrasInteiros = 0;
        for (String caminho : inteiros) {
            int[] t = conteineres.get(caminho);
            extrasInteiros += t[0] - t[1];
        }
        String avisoConteiner = inteiros.isEmpty()
                ? tr(" Foto escondida dentro de arquivo de miniatura é sobrescrita no lugar dela e conferida de novo, pra não sobrar pedaço escavável.",
                     " A hidden photo inside a thumbnail file is overwritten in place and checked again, so no diggable piece is left.",
                     " Una foto oculta dentro de un archivo de miniaturas se sobrescribe en su lugar y se revisa de nuevo, para que no quede ningún pedazo recuperable.")
                : " " + inteiros.size() + (inteiros.size() == 1
                        ? tr(" arquivo de miniatura inteiro será sobrescrito e apagado", " whole thumbnail file will be overwritten and deleted", " archivo de miniaturas entero será sobrescrito y borrado")
                        : tr(" arquivos de miniatura inteiros serão sobrescritos e apagados", " whole thumbnail files will be overwritten and deleted", " archivos de miniaturas enteros serán sobrescritos y borrados"))
                        + tr(" (a maioria das fotos escondidas dele foi selecionada)", " (most of its hidden photos were selected)", " (la mayoría de sus fotos ocultas fueron seleccionadas)")
                        + (extrasInteiros > 0
                            ? tr(", incluindo ", ", including ", ", incluyendo ") + extrasInteiros + (extrasInteiros == 1
                                ? tr(" foto escondida não selecionada dentro dele", " unselected hidden photo inside it", " foto oculta no seleccionada dentro de él")
                                : tr(" fotos escondidas não selecionadas dentro deles", " unselected hidden photos inside them", " fotos ocultas no seleccionadas dentro de ellos"))
                            : "")
                        + tr(", pra nenhuma foto dele voltar na busca seguinte.", ", so none of its photos come back in the next search.", ", para que ninguna foto suya vuelva en la siguiente búsqueda.");
        new AlertDialog.Builder(this)
                .setTitle(tr("Apagar pra sempre?", "Delete forever?", "¿Borrar para siempre?"))
                .setMessage(tr("Você selecionou ", "You selected ", "Seleccionaste ") + sel.size() + (sel.size() == 1 ? tr(" cópia", " copy", " copia") : tr(" cópias", " copies", " copias"))
                        + " (" + tamanhoLegivel(bytes) + ")." + detalhe
                        + "\n\n" + tr("Isso destrói essas cópias neste celular e NÃO tem volta. Quando o Android deixar, o programa sobrescreve o arquivo antes de excluir.",
                                       "This destroys these copies on this phone and there is NO way back. When Android allows, the app overwrites the file before deleting it.",
                                       "Esto destruye estas copias en este celular y NO hay vuelta. Cuando Android lo permite, el programa sobrescribe el archivo antes de borrarlo.") + avisoConteiner
                        + "\n\n" + tr("Limite honesto: não apaga cópia na nuvem, em outro aparelho, na conversa de quem mandou, nem impede o aplicativo de criar outra cópia depois. Item da lixeira do sistema pode pedir uma confirmação do próprio Android.",
                                       "Honest limit: it does not delete copies in the cloud, on another device, or in the sender chat, and it cannot stop an app from creating another copy later. A system trash item may ask for Android own confirmation.",
                                       "Límite honesto: no borra copias en la nube, en otro aparato ni en la conversación de quien lo envió, ni impide que la aplicación cree otra copia después. Un elemento de la papelera del sistema puede pedir confirmación del propio Android.")
                        + "\n\n" + tr("Quer mesmo apagar?", "Really delete?", "¿Seguro que quieres borrar?"))
                .setPositiveButton(tr("Apagar pra sempre", "Delete forever", "Borrar para siempre"), (d, w) -> prepararApagar(sel))
                .setNegativeButton(tr("Cancelar", "Cancel", "Cancelar"), null)
                .show();
    }

    // Samsung/Android moderno: copia de outro aplicativo (WhatsApp etc.)
    // nao apaga so com permissao de leitura. Sem "todos os arquivos", o
    // caminho certo e pedir a confirmacao de exclusao do proprio Android
    // (MediaStore) para a midia conhecida; o que nem assim da (miniatura
    // escondida, arquivo fora da galeria) precisa da permissao de todos
    // os arquivos. Nada e contado como apagado sem apagar de verdade.
    static boolean precisaTodosArquivos(boolean temTodos, int sdk, long offset,
                                        boolean temUri, boolean achouUri) {
        if (temTodos || sdk < 30) return false;
        if (offset >= 0) return true; // foto embutida: precisa escrever no conteiner
        return !temUri && !achouUri;
    }

    void prepararApagar(List<Achado> sel) {
        if (temTodosArquivos() || Build.VERSION.SDK_INT < 30) { apagarPraSempre(sel); return; }
        status.setText(tr("Conferindo o que o Android deixa apagar...",
                "Checking what Android allows deleting...",
                "Revisando lo que Android deja borrar..."));
        exec.execute(() -> {
            List<Achado> sistema = new ArrayList<>();
            List<Achado> bloqueados = new ArrayList<>();
            for (Achado a : sel) {
                boolean achou = false;
                if (a.offset < 0 && a.uri == null) {
                    Uri u = uriMediaStore(a);
                    if (u != null) { a.uri = u; achou = true; }
                }
                if (precisaTodosArquivos(false, Build.VERSION.SDK_INT, a.offset, a.uri != null, achou))
                    bloqueados.add(a);
                else sistema.add(a);
            }
            ui.post(() -> {
                if (bloqueados.isEmpty()) {
                    // Tudo pela confirmacao do Android: nao conta como
                    // apagado ate a pessoa confirmar na tela do sistema.
                    apagarPraSempre(sel);
                    return;
                }
                String msg = tr("Falta permissão pra apagar " + bloqueados.size()
                                + (bloqueados.size() == 1 ? " cópia" : " cópias") + ".",
                                "Permission is missing to delete " + bloqueados.size()
                                + (bloqueados.size() == 1 ? " copy." : " copies."),
                                "Falta permiso para borrar " + bloqueados.size()
                                + (bloqueados.size() == 1 ? " copia." : " copias."))
                        + "\n\n" + tr("O Android não deixa apagar cópia de outro aplicativo nem miniatura escondida só com a permissão de leitura. Pra apagar, ligue a permissão de todos os arquivos deste programa.",
                                "Android does not allow deleting another app copy or a hidden thumbnail with read permission alone. To delete, turn on this app all-files permission.",
                                "Android no deja borrar copia de otra aplicación ni miniatura oculta solo con permiso de lectura. Para borrar, activa el permiso de todos los archivos de este programa.")
                        + "\n\n" + tr("Toque em Abrir configuração, ligue Permitir acesso a todos os arquivos, volte aqui e toque Apagar pra sempre de novo. Nada foi apagado ainda.",
                                "Tap Open settings, turn on Allow access to all files, come back here and tap Delete forever again. Nothing has been deleted yet.",
                                "Toca Abrir ajustes, activa Permitir acceso a todos los archivos, vuelve aquí y toca Borrar para siempre otra vez. Nada fue borrado aún.");
                AlertDialog.Builder b = new AlertDialog.Builder(this)
                        .setTitle(tr("Falta permissão", "Permission missing", "Falta permiso"))
                        .setMessage(msg)
                        .setPositiveButton(tr("Abrir configuração", "Open settings", "Abrir ajustes"),
                                (d, w) -> abrirConfiguracaoTodosArquivos())
                        .setNegativeButton(tr("Cancelar", "Cancel", "Cancelar"), null);
                if (!sistema.isEmpty()) {
                    b.setNeutralButton(tr("Apagar só " + sistema.size() + " com confirmação do Android",
                                    "Delete only " + sistema.size() + " with Android confirmation",
                                    "Borrar solo " + sistema.size() + " con confirmación de Android"),
                            (d, w) -> apagarPraSempre(sistema));
                }
                b.show();
                status.setText(tr("Nada apagado: falta a permissão de todos os arquivos.",
                        "Nothing deleted: all-files permission is missing.",
                        "Nada borrado: falta el permiso de todos los archivos."));
            });
        });
    }

    // Acha a midia no MediaStore pelo caminho, pra pedir a exclusao ao
    // Android (confirmacao do sistema) sem precisar de todos os arquivos.
    Uri uriMediaStore(Achado a) {
        Uri[] colecoes = a.tipo.equals("Vídeo")
                ? new Uri[]{MediaStore.Video.Media.EXTERNAL_CONTENT_URI, MediaStore.Files.getContentUri("external")}
                : a.tipo.equals("Áudio")
                ? new Uri[]{MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, MediaStore.Files.getContentUri("external")}
                : new Uri[]{MediaStore.Images.Media.EXTERNAL_CONTENT_URI, MediaStore.Files.getContentUri("external")};
        String relativo = null;
        String prefixo = Environment.getExternalStorageDirectory().getAbsolutePath() + "/";
        if (a.caminho.startsWith(prefixo)) {
            String resto = a.caminho.substring(prefixo.length());
            int barra = resto.lastIndexOf('/');
            if (barra > 0) relativo = resto.substring(0, barra + 1);
        }
        for (Uri colecao : colecoes) {
            String[][] consultas = relativo != null
                    ? new String[][]{
                        {MediaStore.MediaColumns.RELATIVE_PATH + "=? AND " + MediaStore.MediaColumns.DISPLAY_NAME + "=?", relativo, a.nome},
                        {MediaStore.MediaColumns.DATA + "=?", a.caminho}}
                    : new String[][]{{MediaStore.MediaColumns.DATA + "=?", a.caminho}};
            for (String[] consulta : consultas) {
                try {
                    String[] args = new String[consulta.length - 1];
                    System.arraycopy(consulta, 1, args, 0, args.length);
                    try (Cursor cur = getContentResolver().query(colecao,
                            new String[]{MediaStore.MediaColumns._ID}, consulta[0], args, null)) {
                        if (cur != null && cur.moveToFirst())
                            return ContentUris.withAppendedId(colecao, cur.getLong(0));
                    }
                } catch (Exception e) { /* tenta a proxima consulta */ }
            }
        }
        return null;
    }

    void apagarPraSempre(List<Achado> sel) {
        // Trava de seguranca: so apaga item achado na lista E selecionado.
        // Arquivo normal do celular, fora da selecao, nunca entra aqui.
        List<Achado> conferidos = new ArrayList<>();
        synchronized (this) {
            for (Achado a : sel) if (a.selecionado && todos.contains(a)) conferidos.add(a);
        }
        final List<Achado> apagar = conferidos;
        sel = apagar;
        if (sel.isEmpty()) { toast(tr("Nada selecionado pra apagar.", "Nothing selected to delete.", "Nada seleccionado para borrar.")); return; }
        // Plano por conteiner, com a trava conferida acima: conteiner com a
        // maioria das fotos escondidas selecionada e apagado inteiro (uma
        // vez so); os demais itens embutidos sao tratados em lote por
        // conteiner, com reconferencia de residuo escavavel no fim.
        final Set<String> inteiros;
        final List<Achado> extrasConteiner = new ArrayList<>();
        synchronized (this) {
            inteiros = conteineresParaApagarInteiros(mapaConteineres(todos));
            for (Achado a : todos)
                if (!a.selecionado && a.uri == null && inteiros.contains(a.caminho))
                    extrasConteiner.add(a);
        }
        apagando = true;
        atualizarResumo();
        ultimoProgressoMs = 0;
        mostrarProgresso(tr("Apagando pra sempre", "Deleting forever", "Borrando para siempre"), 0, sel.size());
        exec.execute(() -> {
            int apagados = 0, sobrescritos = 0, falhou = 0, feito = 0;
            List<Achado> removidos = new ArrayList<>();
            List<Achado> sistema = new ArrayList<>();
            Set<String> conteineresApagados = new HashSet<>();
            Set<String> conteineresFalhou = new HashSet<>();
            Map<Achado, Integer> resultadosEmbutidos = new IdentityHashMap<>();
            for (Achado a : apagar) {
                int r;
                if (a.offset >= 0 && inteiros.contains(a.caminho)) {
                    if (conteineresApagados.contains(a.caminho)) r = 2;
                    else if (conteineresFalhou.contains(a.caminho)) r = 0;
                    else {
                        r = apagarConteinerInteiro(a.caminho);
                        if (r > 0) conteineresApagados.add(a.caminho);
                        else conteineresFalhou.add(a.caminho);
                    }
                } else if (a.offset >= 0) {
                    Integer pronto = resultadosEmbutidos.get(a);
                    if (pronto == null) {
                        resultadosEmbutidos.putAll(apagarEmbutidosDoConteiner(a.caminho, apagar));
                        pronto = resultadosEmbutidos.get(a);
                    }
                    r = pronto == null ? 0 : pronto;
                } else {
                    r = apagarAchado(a);
                }
                feito++;
                mostrarProgresso(tr("Apagando pra sempre", "Deleting forever", "Borrando para siempre"), feito, apagar.size());
                if (r == 2) { apagados++; sobrescritos++; removidos.add(a); }
                else if (r == 1) { apagados++; removidos.add(a); }
                else if (r == 3) { sistema.add(a); }
                else falhou++;
            }
            int apagadosF = apagados, sobrescritosF = sobrescritos, falhouF = falhou;
            List<Achado> extrasRemovidos = new ArrayList<>();
            for (Achado a : extrasConteiner)
                if (conteineresApagados.contains(a.caminho)) extrasRemovidos.add(a);
            ui.post(() -> {
                synchronized (this) { todos.removeAll(removidos); todos.removeAll(extrasRemovidos); }
                for (Achado a : removidos) {
                    cacheMini.remove(a.chave() + "@180");
                    cacheMini.remove(a.chave() + "@700");
                }
                apagando = false;
                progresso.setVisibility(View.GONE);
                aplicarFiltros();
                if (!sistema.isEmpty()) {
                    aguardandoSistema.clear();
                    aguardandoSistema.addAll(sistema);
                    status.setText(tr("Apaguei ", "Deleted ", "Borré ") + apagadosF + tr(" cópias", " copies", " copias")
                            + (sobrescritosF > 0 ? " (" + sobrescritosF + tr(" sobrescritas antes)", " overwritten first)", " sobrescritas antes)") : "")
                            + tr(". Faltam ", ". Still left: ", ". Faltan ") + sistema.size() + tr(" da lixeira do sistema: confirme na tela do Android.", " from the system trash: confirm on the Android screen.", " de la papelera del sistema: confirma en la pantalla de Android."));
                    pedirExclusaoSistema(sistema);
                } else {
                    status.setText(tr("Pronto: ", "Done: ", "Listo: ") + apagadosF + tr(" cópias apagadas pra sempre", " copies deleted forever", " copias borradas para siempre")
                            + (sobrescritosF > 0 ? ", " + sobrescritosF + tr(" sobrescritas antes de excluir", " overwritten before deleting", " sobrescritas antes de borrar") : "")
                            + (falhouF > 0 ? ". " + falhouF + tr(" não deram certo e NÃO foram apagadas. Toque em Todos os arquivos nas opções, ligue a permissão e tente de novo.", " failed and were NOT deleted. Tap All files in options, turn on the permission and try again.", " fallaron y NO fueron borradas. Toca Todos los archivos en opciones, activa el permiso e inténtalo otra vez.") : "."));
                    toast(apagadosF + tr(" apagadas pra sempre.", " deleted forever.", " borradas para siempre."));
                }
            });
        });
    }

    // caminho -> [total de fotos escondidas listadas, selecionadas]
    Map<String, int[]> mapaConteineres(List<Achado> base) {
        Map<String, int[]> mapa = new HashMap<>();
        for (Achado a : base) {
            if (a.offset < 0) continue;
            int[] t = mapa.computeIfAbsent(a.caminho, k -> new int[2]);
            t[0]++;
            if (a.selecionado) t[1]++;
        }
        return mapa;
    }

    // Maioria selecionada (ou todas): apaga o conteiner inteiro, senao o
    // resto dele continuava escavavel e voltava na busca seguinte.
    Set<String> conteineresParaApagarInteiros(Map<String, int[]> mapa) {
        Set<String> inteiros = new HashSet<>();
        for (Map.Entry<String, int[]> e : mapa.entrySet())
            if (e.getValue()[1] > 0 && e.getValue()[1] * 2 > e.getValue()[0])
                inteiros.add(e.getKey());
        return inteiros;
    }

    // Sobrescreve o conteiner inteiro, trunca e exclui.
    int apagarConteinerInteiro(String caminho) {
        try {
            File f = new File(caminho);
            if (!f.exists()) return 1;
            boolean sobrescreveu = sobrescreverArquivo(f);
            boolean apagou = f.delete();
            if (apagou) {
                MediaScannerConnection.scanFile(this, new String[]{caminho}, null, null);
                return sobrescreveu ? 2 : 1;
            }
            return 0;
        } catch (Exception e) { return 0; }
    }

    // Itens embutidos selecionados de um conteiner que NAO vai inteiro:
    // sobrescreve cada trecho e depois reescava o conteiner; qualquer
    // JPEG que ainda sobreponha um trecho apagado (cauda de foto com
    // miniatura EXIF, fragmento) e sobrescrito tambem, ate nao restar
    // nada escavavel daquelas fotos. Vizinho nao selecionado fica intacto.
    Map<Achado, Integer> apagarEmbutidosDoConteiner(String caminho, List<Achado> apagar) {
        Map<Achado, Integer> resultados = new IdentityHashMap<>();
        List<Achado> itens = new ArrayList<>();
        for (Achado a : apagar) if (a.offset >= 0 && a.caminho.equals(caminho)) itens.add(a);
        File f = new File(caminho);
        if (!f.exists()) {
            for (Achado a : itens) resultados.put(a, 1);
            return resultados;
        }
        List<long[]> faixasApagadas = new ArrayList<>();
        for (Achado a : itens) {
            boolean ok = sobrescreverTrecho(f, a.offset, a.comprimento);
            resultados.put(a, ok ? 2 : 0);
            if (ok) faixasApagadas.add(new long[]{a.offset, a.offset + a.comprimento});
        }
        for (int tentativa = 0; tentativa < 8 && !faixasApagadas.isEmpty(); tentativa++) {
            List<long[]> restantes = acharJpegsEmbutidos(f, 30000);
            boolean achouResiduo = false;
            for (long[] faixa : restantes) {
                long ini = faixa[0], fim = faixa[0] + faixa[1];
                for (long[] apagada : faixasApagadas) {
                    if (ini < apagada[1] && fim > apagada[0]) {
                        sobrescreverTrecho(f, ini, faixa[1]);
                        apagada[0] = Math.min(apagada[0], ini);
                        apagada[1] = Math.max(apagada[1], fim);
                        achouResiduo = true;
                        break;
                    }
                }
            }
            if (!achouResiduo) break;
        }
        // Conferencia final: se ainda resta JPEG sobrepondo algum item, ele falhou.
        List<long[]> restantes = acharJpegsEmbutidos(f, 30000);
        for (Achado a : itens) {
            if (resultados.get(a) != 2) continue;
            for (long[] faixa : restantes) {
                if (faixa[0] < a.offset + a.comprimento && faixa[0] + faixa[1] > a.offset) {
                    resultados.put(a, 0);
                    break;
                }
            }
        }
        return resultados;
    }

    // 2 = sobrescreveu e apagou; 1 = apagou sem sobrescrever;
    // 3 = precisa confirmacao do sistema; 0 = falhou.
    int apagarAchado(Achado a) {
        try {
            if (a.offset >= 0) {
                // Foto embutida avulsa: trecho + neutralizacao de residuo.
                Integer r = apagarEmbutidosDoConteiner(a.caminho,
                        Collections.singletonList(a)).get(a);
                return r == null ? 0 : r;
            }
            if (a.uri != null) {
                boolean sobrescreveu = sobrescreverUri(a.uri, a.tamanho);
                try {
                    int n = getContentResolver().delete(a.uri, null, null);
                    if (n > 0) return sobrescreveu ? 2 : 1;
                } catch (SecurityException e) {
                    return Build.VERSION.SDK_INT >= 30 ? 3 : 0;
                }
                return Build.VERSION.SDK_INT >= 30 ? 3 : 0;
            }
            File f = new File(a.caminho);
            if (!f.exists()) return 1;
            boolean sobrescreveu = sobrescreverArquivo(f);
            boolean apagou = f.delete();
            if (apagou) {
                MediaScannerConnection.scanFile(this, new String[]{a.caminho}, null, null);
                return sobrescreveu ? 2 : 1;
            }
            return 0;
        } catch (Exception e) { return 0; }
    }

    boolean sobrescreverArquivo(File f) {
        long tam = f.length();
        if (tam <= 0) return false;
        boolean ok = sobrescreverTrecho(f, 0, tam);
        if (ok) {
            try (RandomAccessFile raf = new RandomAccessFile(f, "rw")) {
                raf.setLength(0);
                raf.getFD().sync();
            } catch (Exception e) { /* segue pra exclusao */ }
        }
        return ok;
    }

    // Sobrescreve com zeros e depois com bytes aleatorios, forcando a
    // gravacao. Em memoria flash o Android pode guardar bloco antigo por
    // um tempo; e o maximo que um app sem root consegue fazer.
    boolean sobrescreverTrecho(File f, long inicio, long comprimento) {
        if (comprimento <= 0) return false;
        try (RandomAccessFile raf = new RandomAccessFile(f, "rw")) {
            byte[] zeros = new byte[65536];
            byte[] aleatorio = new byte[65536];
            SecureRandom sorteio = new SecureRandom();
            for (int passada = 0; passada < 2; passada++) {
                raf.seek(inicio);
                long resta = comprimento;
                while (resta > 0) {
                    int n = (int) Math.min(65536, resta);
                    if (passada == 1) sorteio.nextBytes(aleatorio);
                    raf.write(passada == 0 ? zeros : aleatorio, 0, n);
                    resta -= n;
                }
                raf.getFD().sync();
            }
            return true;
        } catch (Exception e) { return false; }
    }

    boolean sobrescreverUri(Uri uri, long tamanho) {
        if (tamanho <= 0) return false;
        try (OutputStream out = getContentResolver().openOutputStream(uri, "wt")) {
            if (out == null) return false;
            byte[] zeros = new byte[65536];
            long resta = tamanho;
            while (resta > 0) {
                int n = (int) Math.min(zeros.length, resta);
                out.write(zeros, 0, n);
                resta -= n;
            }
            out.flush();
            return true;
        } catch (Exception e) { return false; }
    }

    void pedirExclusaoSistema(List<Achado> sistema) {
        if (Build.VERSION.SDK_INT < 30) return;
        try {
            List<Uri> uris = new ArrayList<>();
            for (Achado a : sistema) if (a.uri != null) uris.add(a.uri);
            PendingIntent pedido = MediaStore.createDeleteRequest(getContentResolver(), uris);
            startIntentSenderForResult(pedido.getIntentSender(), 77, null, 0, 0, 0);
        } catch (Exception e) {
            toast(tr("O Android não abriu a confirmação de exclusão.", "Android did not open the delete confirmation.", "Android no abrió la confirmación de borrado."));
        }
    }

    @Override protected void onActivityResult(int pedido, int resultado, Intent dados) {
        super.onActivityResult(pedido, resultado, dados);
        if (pedido != 77) return;
        if (resultado == RESULT_OK && !aguardandoSistema.isEmpty()) {
            int n = aguardandoSistema.size();
            synchronized (this) { todos.removeAll(aguardandoSistema); }
            aguardandoSistema.clear();
            aplicarFiltros();
            status.setText(tr("Pronto: o Android apagou ", "Done: Android deleted ", "Listo: Android borró ") + n + tr(" da lixeira do sistema.", " from the system trash.", " de la papelera del sistema."));
            toast(n + tr(" apagadas da lixeira.", " deleted from trash.", " borradas de la papelera."));
        } else {
            aguardandoSistema.clear();
            status.setText(tr("Exclusão da lixeira cancelada. Nada foi apagado dessa parte.", "Trash deletion cancelled. Nothing from that part was deleted.", "Borrado de papelera cancelado. Nada de esa parte fue borrado."));
        }
    }

    boolean copiarParaRecuperadas(Achado a) {
        try {
            String nome = a.nome;
            if (extensao(nome).isEmpty()) nome = nome + (a.tipo.equals("Foto") ? ".jpg" : a.tipo.equals("Vídeo") ? ".mp4" : ".mp3");
            Uri colecao; String pasta;
            if (a.tipo.equals("Vídeo")) { colecao = MediaStore.Video.Media.EXTERNAL_CONTENT_URI; pasta = Environment.DIRECTORY_MOVIES + "/" + pastaRecuperadas(); }
            else if (a.tipo.equals("Áudio")) { colecao = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI; pasta = Environment.DIRECTORY_MUSIC + "/" + pastaRecuperadas(); }
            else { colecao = MediaStore.Images.Media.EXTERNAL_CONTENT_URI; pasta = Environment.DIRECTORY_PICTURES + "/" + pastaRecuperadas(); }
            ContentValues v = new ContentValues();
            v.put(MediaStore.MediaColumns.DISPLAY_NAME, nome);
            v.put(MediaStore.MediaColumns.MIME_TYPE, a.mime == null ? mimePorExt(extensao(nome)) : a.mime);
            if (Build.VERSION.SDK_INT >= 29) {
                v.put(MediaStore.MediaColumns.RELATIVE_PATH, pasta);
                v.put(MediaStore.MediaColumns.IS_PENDING, 1);
            }
            Uri destino = getContentResolver().insert(colecao, v);
            if (destino == null) return false;
            try (OutputStream out = getContentResolver().openOutputStream(destino)) {
                if (out == null) return false;
                byte[] buf = new byte[65536];
                if (a.offset >= 0) {
                    try (RandomAccessFile raf = new RandomAccessFile(a.caminho, "r")) {
                        raf.seek(a.offset);
                        long resta = a.comprimento;
                        while (resta > 0) {
                            int n = raf.read(buf, 0, (int) Math.min(buf.length, resta));
                            if (n <= 0) break;
                            out.write(buf, 0, n); resta -= n;
                        }
                    }
                } else {
                    InputStream in = a.uri != null ? getContentResolver().openInputStream(a.uri)
                            : new FileInputStream(a.caminho);
                    try (InputStream fechar = in) {
                        int n; while ((n = fechar.read(buf)) > 0) out.write(buf, 0, n);
                    }
                }
            }
            if (Build.VERSION.SDK_INT >= 29) {
                ContentValues pronto = new ContentValues();
                pronto.put(MediaStore.MediaColumns.IS_PENDING, 0);
                getContentResolver().update(destino, pronto, null, null);
            }
            return true;
        } catch (Exception e) { return false; }
    }
}
