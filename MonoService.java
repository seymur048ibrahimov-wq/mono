package az.seymur.asistent;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.graphics.Color;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import org.json.JSONArray;
import org.json.JSONObject;

import java.util.*;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

/* Ekran idaresi: Mono basqa tetbiqlerde oxuyur, basir, yazir. */
public class MonoService extends AccessibilityService {

    static volatile MonoService instance;
    static volatile boolean stopRequested = false;

    /* Bu tetbiqlere Mono toxunmur: bank, pul, parol, sistem ayarlari */
    private static final String[] BLOCKED = {
            "bank", "m10", "wallet", "kapital", "pasha", "birbank", "leo", "abb", "rabita",
            "yelo", "emanat", "million", "portmanat", "pay", "password", "authenticator",
            "keepass", "bitwarden", "asan", "com.android.settings", "packageinstaller",
            "permissioncontroller", "systemui", "az.seymur.asistent", "com.android.vending"
    };

    /* Bu sozler olan duymeye basmazdan evvel tesdiq istenilir */
    private static final String[] RISKY = {
            "send", "gönder", "göndər", "отправ", "pay", "ödə", "öde", "оплат", "buy", "al ", "satın",
            "купить", "delete", "sil", "удал", "confirm", "təsdiq", "onayla", "подтверд", "order",
            "sifariş", "заказ", "transfer", "köçür", "перевод", "post", "paylaş", "share",
            "publish", "install", "quraşdır", "ok", "yes", "bəli", "да", "call", "zəng"
    };

    private final List<AccessibilityNodeInfo> nodes = new ArrayList<>();
    private final List<String> labels = new ArrayList<>();
    private final Handler main = new Handler(Looper.getMainLooper());
    private View stopButton;

    @Override
    protected void onServiceConnected() {
        instance = this;
    }

    @Override
    public void onDestroy() {
        instance = null;
        super.onDestroy();
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
    }

    @Override
    public void onInterrupt() {
    }

    private <T> T onMain(Callable<T> work) throws Exception {
        FutureTask<T> task = new FutureTask<>(work);
        main.post(task);
        return task.get(15, TimeUnit.SECONDS);
    }

    private static boolean blocked(CharSequence pkg) {
        if (pkg == null) return true;
        String p = pkg.toString().toLowerCase(Locale.ROOT);
        for (String b : BLOCKED) if (p.contains(b)) return true;
        return false;
    }

    private AccessibilityNodeInfo root() throws Exception {
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null) throw new Exception("Ekran oxunmur, bir az gözlə");
        if (blocked(root.getPackageName()))
            throw new Exception("Bu ekran Mono üçün bağlıdır (bank, parol, ayarlar və ya Mono özü)");
        return root;
    }

    JSONObject readScreen() throws Exception {
        return onMain(() -> {
            AccessibilityNodeInfo root = root();
            nodes.clear();
            labels.clear();
            JSONArray items = new JSONArray();
            walk(root, items, 0);
            return new JSONObject().put("app", String.valueOf(root.getPackageName())).put("items", items);
        });
    }

    private void walk(AccessibilityNodeInfo n, JSONArray out, int depth) throws Exception {
        if (n == null || nodes.size() >= 90 || depth > 40) return;
        if (n.isVisibleToUser()) {
            String label = n.isPassword() ? "(parol xanası)" : labelOf(n);
            if (!label.isEmpty() || n.isClickable() || n.isEditable()) {
                if (label.isEmpty()) label = childLabel(n, 0);
                JSONObject o = new JSONObject().put("i", nodes.size()).put("text", label);
                if (n.isClickable()) o.put("clickable", true);
                if (n.isEditable()) o.put("editable", true);
                out.put(o);
                nodes.add(n);
                labels.add(label);
            }
        }
        for (int i = 0; i < n.getChildCount(); i++) walk(n.getChild(i), out, depth + 1);
    }

    private static String labelOf(AccessibilityNodeInfo n) {
        CharSequence t = n.getText();
        if (t == null || t.length() == 0) t = n.getContentDescription();
        if (t == null) return "";
        String s = t.toString().trim();
        return s.length() > 150 ? s.substring(0, 150) : s;
    }

    private static String childLabel(AccessibilityNodeInfo n, int depth) {
        for (int i = 0; i < n.getChildCount() && depth < 4; i++) {
            AccessibilityNodeInfo c = n.getChild(i);
            if (c == null || c.isPassword()) continue;
            String s = labelOf(c);
            if (s.isEmpty()) s = childLabel(c, depth + 1);
            if (!s.isEmpty()) return s;
        }
        return "";
    }

    /* Basmazdan evvel: tesdiq lazimdirsa duymenin adini qaytarir, yoxsa null */
    String riskOf(int index) throws Exception {
        return onMain(() -> {
            root();
            if (index < 0 || index >= nodes.size()) throw new Exception("Belə element yoxdur");
            String label = labels.get(index);
            if (label.isEmpty()) return "(adsız düymə)";
            String low = " " + label.toLowerCase(Locale.ROOT) + " ";
            for (String w : RISKY) {
                // qisa sozler yalniz ayrica soz kimi
                if (low.contains(w.length() <= 3 ? " " + w.trim() + " " : w)) return label;
            }
            return null;
        });
    }

    boolean tap(int index) throws Exception {
        return onMain(() -> {
            root();
            AccessibilityNodeInfo n = nodes.get(index);
            if (!n.refresh()) throw new Exception("Ekran dəyişib, yenidən oxu");
            for (AccessibilityNodeInfo p = n; p != null; p = p.getParent())
                if (p.isClickable()) return p.performAction(AccessibilityNodeInfo.ACTION_CLICK);
            return n.performAction(AccessibilityNodeInfo.ACTION_CLICK);
        });
    }

    boolean type(int index, String text) throws Exception {
        return onMain(() -> {
            root();
            if (index < 0 || index >= nodes.size()) throw new Exception("Belə element yoxdur");
            AccessibilityNodeInfo n = nodes.get(index);
            if (!n.refresh() || !n.isEditable() || n.isPassword()) throw new Exception("Bura yazmaq olmaz");
            Bundle args = new Bundle();
            args.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text);
            return n.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args);
        });
    }

    boolean scroll(boolean down) throws Exception {
        return onMain(() -> {
            root();
            DisplayMetrics d = getResources().getDisplayMetrics();
            Path path = new Path();
            path.moveTo(d.widthPixels / 2f, d.heightPixels * (down ? 0.7f : 0.3f));
            path.lineTo(d.widthPixels / 2f, d.heightPixels * (down ? 0.3f : 0.7f));
            return dispatchGesture(new GestureDescription.Builder()
                    .addStroke(new GestureDescription.StrokeDescription(path, 0, 300)).build(), null, null);
        });
    }

    boolean key(String name) throws Exception {
        int action;
        switch (name) {
            case "back": action = GLOBAL_ACTION_BACK; break;
            case "home": action = GLOBAL_ACTION_HOME; break;
            case "recents": action = GLOBAL_ACTION_RECENTS; break;
            case "notifications": action = GLOBAL_ACTION_NOTIFICATIONS; break;
            default: throw new Exception("back, home, recents və ya notifications");
        }
        return onMain(() -> performGlobalAction(action));
    }

    private WindowManager.LayoutParams overlay(int width, int gravity) {
        WindowManager.LayoutParams p = new WindowManager.LayoutParams(width,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT);
        p.gravity = gravity;
        return p;
    }

    /* Mono isleyende ekranda DAYANDIR duymesi */
    void showStop(boolean show) {
        main.post(() -> {
            WindowManager wm = (WindowManager) getSystemService(WINDOW_SERVICE);
            if (show && stopButton == null) {
                Button b = new Button(this);
                b.setText("⏹ Mono-nu dayandır");
                b.setOnClickListener(v -> stopRequested = true);
                wm.addView(b, overlay(WindowManager.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.END));
                stopButton = b;
            } else if (!show && stopButton != null) {
                wm.removeView(stopButton);
                stopButton = null;
            }
        });
    }

    /* Basqa tetbiqin ustunde tesdiq penceresi. Cavab olmasa 60 saniyeden sonra "Xeyr". */
    boolean confirm(String title, String message) throws InterruptedException {
        CountDownLatch latch = new CountDownLatch(1);
        boolean[] ok = {false};
        View[] shown = {null};
        main.post(() -> {
            LinearLayout box = new LinearLayout(this);
            box.setOrientation(LinearLayout.VERTICAL);
            box.setBackgroundColor(Color.rgb(30, 34, 46));
            box.setPadding(40, 30, 40, 30);
            TextView t = new TextView(this);
            t.setText(title + "\n\n" + message);
            t.setTextColor(Color.WHITE);
            t.setTextSize(17);
            ScrollView s = new ScrollView(this);
            s.addView(t);
            box.addView(s, new LinearLayout.LayoutParams(-1,
                    getResources().getDisplayMetrics().heightPixels / 3));
            LinearLayout row = new LinearLayout(this);
            Button no = new Button(this);
            no.setText("Xeyr");
            no.setOnClickListener(v -> latch.countDown());
            Button yes = new Button(this);
            yes.setText("Bəli");
            yes.setFilterTouchesWhenObscured(true);
            yes.setOnClickListener(v -> {
                ok[0] = true;
                latch.countDown();
            });
            row.addView(no, new LinearLayout.LayoutParams(0, -2, 1));
            row.addView(yes, new LinearLayout.LayoutParams(0, -2, 1));
            box.addView(row);
            ((WindowManager) getSystemService(WINDOW_SERVICE))
                    .addView(box, overlay(WindowManager.LayoutParams.MATCH_PARENT, Gravity.BOTTOM));
            shown[0] = box;
        });
        latch.await(60, TimeUnit.SECONDS);
        main.post(() -> {
            if (shown[0] != null)
                ((WindowManager) getSystemService(WINDOW_SERVICE)).removeView(shown[0]);
        });
        return ok[0];
    }
}
