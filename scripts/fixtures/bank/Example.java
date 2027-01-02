package com.breckneck.bankfixture;

import android.app.Activity;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

public final class Example extends Activity {
    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        if (getIntent().getBooleanExtra("share", false)) {
            try (java.io.FileOutputStream out = openFileOutput("test.csv", MODE_PRIVATE)) {
                out.write("Date,Amount,Description\n2026-01-02,-135,Cafe\n".getBytes(java.nio.charset.StandardCharsets.UTF_8));
            } catch (java.io.IOException e) {
                throw new IllegalStateException(e);
            }
            startActivity(new Intent(Intent.ACTION_SEND).setPackage("com.breckneck.debtbook")
                .setType("text/csv").putExtra(Intent.EXTRA_STREAM, Statement.URI)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));
            finish();
            return;
        }
        post(this, getIntent());
        finish();
    }

    // The instrumentation test waits for "am broadcast" to finish before
    // allowing the next change of consent. Activity startup is asynchronous.
    public static final class Publish extends android.content.BroadcastReceiver {
        @Override public void onReceive(android.content.Context context, Intent intent) {
            post(context, intent);
            setResultCode(Activity.RESULT_OK);
        }
    }

    private static void post(android.content.Context context, Intent intent) {
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        Notification.Builder builder;
        if (Build.VERSION.SDK_INT >= 26) {
            manager.createNotificationChannel(new NotificationChannel(
                "ledger", "Synthetic alert", NotificationManager.IMPORTANCE_LOW));
            builder = new Notification.Builder(context, "ledger");
        } else {
            builder = new Notification.Builder(context);
        }
        int amount = intent.getIntExtra("amount", 360);
        String day = new SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(new Date());
        String body = "Карта ••8600 Списано " + amount + " ₽. Кафе. Остаток 92 640 ₽. " + day;
        if (intent.getBooleanExtra("draft", false)) body = "Покупка " + amount + " ₽. Доступно 72 ₽.";
        if (amount == 0) body = "Код подтверждения покупки 360 ₽";
        manager.notify(intent.getIntExtra("id", 1), builder
            .setSmallIcon(android.R.drawable.ic_dialog_info).setContentTitle("Aftersum Test Bank")
            .setContentText(body).setStyle(new Notification.BigTextStyle().bigText(body)).build());
    }
}
