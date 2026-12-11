package br.aumentarvolume.app;

import android.content.Context;

import java.io.BufferedReader;
import java.io.Closeable;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.Locale;

/**
 * Anota com hora o que o reforço fez, para o diagnóstico. Fica num arquivo do próprio app,
 * então também mostra quando o Android fechou o app no meio do caminho. Nada sai do celular
 * a não ser que a pessoa copie o diagnóstico e cole em algum lugar.
 */
final class Registro {
    private static final int MAXIMO = 150;
    private static final ArrayList<String> linhas = new ArrayList<String>();
    private static File arquivo;

    private Registro() {
    }

    static synchronized void iniciar(Context c) {
        if (arquivo != null) return;
        arquivo = new File(c.getFilesDir(), "registro.txt");
        BufferedReader r = null;
        try {
            r = new BufferedReader(new InputStreamReader(new FileInputStream(arquivo), "UTF-8"));
            String l;
            while ((l = r.readLine()) != null) linhas.add(l);
        } catch (Exception ignorado) {
        } finally {
            fechar(r);
        }
        while (linhas.size() > MAXIMO) linhas.remove(0);
    }

    static synchronized void anotar(String s) {
        String hora = new SimpleDateFormat("dd/MM HH:mm:ss", Locale.US).format(new Date());
        linhas.add(hora + "  " + s);
        while (linhas.size() > MAXIMO) linhas.remove(0);
        salvar();
    }

    static synchronized String texto() {
        StringBuilder sb = new StringBuilder();
        for (String l : linhas) sb.append(l).append('\n');
        return sb.toString();
    }

    private static void salvar() {
        if (arquivo == null) return;
        Writer w = null;
        try {
            w = new OutputStreamWriter(new FileOutputStream(arquivo), "UTF-8");
            for (String l : linhas) {
                w.write(l);
                w.write('\n');
            }
        } catch (Exception ignorado) {
        } finally {
            fechar(w);
        }
    }

    private static void fechar(Closeable c) {
        if (c == null) return;
        try {
            c.close();
        } catch (Exception ignorado) {
        }
    }
}
