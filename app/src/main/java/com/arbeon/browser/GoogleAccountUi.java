package com.arbeon.browser;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.SharedPreferences;
import android.graphics.Typeface;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.credentials.Credential;
import androidx.credentials.CredentialManager;
import androidx.credentials.CustomCredential;
import androidx.credentials.GetCredentialRequest;
import androidx.credentials.GetCredentialResponse;
import androidx.credentials.CredentialManagerCallback;
import androidx.credentials.exceptions.GetCredentialException;

import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption;
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential;
import com.google.android.libraries.identity.googleid.GoogleIdTokenParsingException;

import java.util.concurrent.Executor;

/** Login Google nativo. Nunca guarda a senha nem o ID token no aparelho. */
final class GoogleAccountUi {
    private GoogleAccountUi() {}

    static void show(Activity a, Runnable onChanged) {
        SharedPreferences p = a.getSharedPreferences("arbeon", Activity.MODE_PRIVATE);
        String email = p.getString("google_email", "");
        String name = p.getString("google_name", "");
        boolean connected = !email.isEmpty();

        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        box.setPadding(24, 18, 24, 8);

        TextView avatar = new TextView(a);
        avatar.setText(connected ? first(name, email) : "G");
        avatar.setTextColor(0xFF202124);
        avatar.setTextSize(27);
        avatar.setTypeface(Typeface.DEFAULT_BOLD);
        avatar.setGravity(Gravity.CENTER);
        android.graphics.drawable.GradientDrawable circle = new android.graphics.drawable.GradientDrawable();
        circle.setShape(android.graphics.drawable.GradientDrawable.OVAL);
        circle.setColor(0xFFE8EAED);
        avatar.setBackground(circle);
        box.addView(avatar, new LinearLayout.LayoutParams(76, 76));

        TextView title = new TextView(a);
        title.setText(connected ? (name.isEmpty() ? "Conta conectada" : name) : "Sua conta Google");
        title.setTextColor(0xFF202124);
        title.setTextSize(19);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(-1, -2);
        tp.topMargin = 14;
        box.addView(title, tp);

        TextView detail = new TextView(a);
        detail.setText(connected ? email : "Entre para usar seu perfil Google no Chrome+.");
        detail.setTextColor(0xFF5F6368);
        detail.setTextSize(14);
        detail.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams dp = new LinearLayout.LayoutParams(-1, -2);
        dp.topMargin = 6;
        box.addView(detail, dp);

        AlertDialog dialog = new AlertDialog.Builder(a)
                .setTitle("Conta Google")
                .setView(box)
                .setPositiveButton(connected ? "Gerenciar conta" : "Fazer login com Google", null)
                .setNegativeButton(connected ? "Sair da conta" : "Fechar", null)
                .create();
        dialog.setOnShowListener(v -> {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(btn -> {
                if (connected) {
                    try {
                        a.startActivity(new android.content.Intent(android.content.Intent.ACTION_VIEW,
                                android.net.Uri.parse("https://myaccount.google.com/")));
                    } catch (Exception ignored) {}
                } else {
                    dialog.dismiss();
                    signIn(a, onChanged);
                }
            });
            dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setOnClickListener(btn -> {
                if (connected) {
                    p.edit().remove("google_email").remove("google_name").remove("google_id").apply();
                    if (onChanged != null) onChanged.run();
                    Toast.makeText(a, "Conta desconectada do Chrome+", Toast.LENGTH_SHORT).show();
                }
                dialog.dismiss();
            });
        });
        dialog.show();
    }

    private static String first(String name, String email) {
        String s = name == null || name.trim().isEmpty() ? email : name;
        return s.substring(0, 1).toUpperCase(java.util.Locale.ROOT);
    }

    private static void signIn(Activity a, Runnable onChanged) {
        String clientId = a.getString(R.string.google_web_client_id).trim();
        if (clientId.isEmpty() || clientId.startsWith("COLOQUE_")) {
            new AlertDialog.Builder(a)
                    .setTitle("Configuração necessária")
                    .setMessage("O login Google já está preparado no aplicativo, mas falta configurar o ID do cliente OAuth do tipo Aplicativo da Web no Google Cloud. Sem esse ID, o Google não libera o login.")
                    .setPositiveButton("Entendi", null)
                    .show();
            return;
        }

        try {
            GetSignInWithGoogleOption option =
                    new GetSignInWithGoogleOption.Builder(clientId).build();
            GetCredentialRequest request = new GetCredentialRequest.Builder()
                    .addCredentialOption(option)
                    .build();
            CredentialManager manager = CredentialManager.create(a);
            Executor main = command -> new Handler(Looper.getMainLooper()).post(command);
            manager.getCredentialAsync(a, request, null, main,
                    new CredentialManagerCallback<GetCredentialResponse, GetCredentialException>() {
                        @Override
                        public void onResult(GetCredentialResponse response) {
                            Credential credential = response.getCredential();
                            if (credential instanceof CustomCredential
                                    && GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
                                    .equals(credential.getType())) {
                                try {
                                    GoogleIdTokenCredential google =
                                            GoogleIdTokenCredential.createFrom(credential.getData());
                                    SharedPreferences p = a.getSharedPreferences("arbeon", Activity.MODE_PRIVATE);
                                    p.edit()
                                            .putString("google_id", google.getId())
                                            .putString("google_email", google.getId())
                                            .putString("google_name", google.getDisplayName() == null ? "" : google.getDisplayName())
                                            .apply();
                                    Toast.makeText(a, "Conta Google conectada", Toast.LENGTH_LONG).show();
                                    if (onChanged != null) onChanged.run();
                                } catch (GoogleIdTokenParsingException e) {
                                    Toast.makeText(a, "Não foi possível ler a conta Google.", Toast.LENGTH_LONG).show();
                                }
                            } else {
                                Toast.makeText(a, "O Google retornou uma credencial incompatível.", Toast.LENGTH_LONG).show();
                            }
                        }

                        @Override
                        public void onError(GetCredentialException e) {
                            Toast.makeText(a, "Login Google não concluído: " + e.getMessage(), Toast.LENGTH_LONG).show();
                        }
                    });
        } catch (Exception e) {
            Toast.makeText(a, "Não foi possível iniciar o login Google.", Toast.LENGTH_LONG).show();
        }
    }
}
