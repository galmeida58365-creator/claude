package br.aumentarvolume.app;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

/**
 * Religa o reforço quando o celular liga ou quando o app é atualizado, se ele estava ligado.
 * Assim ele já está rodando antes de abrir o YouTube Music e pega o aviso da música.
 */
public class Inicio extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent i) {
        if (!c.getSharedPreferences("cfg", 0).getBoolean("ligado", false)) return;
        Registro.iniciar(c);
        String porque = Intent.ACTION_MY_PACKAGE_REPLACED.equals(i.getAction()) ? "app atualizado" : "celular ligou";
        Intent s = new Intent(c, BoostService.class).putExtra(BoostService.EXTRA_ORIGEM, porque);
        try {
            if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(s);
            else c.startService(s);
        } catch (Throwable t) {
            Registro.anotar("Não consegui religar sozinho (" + porque + "): " + t);
        }
    }
}
