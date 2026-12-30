package net.kdt.pojavlaunch.customcontrols.keyboard;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;

import java.util.ArrayList;
import java.util.List;

/** Встроенная игровая клавиатура: рисуется поверх игры и не использует клавиатуру Android. */
public class GameKeyboardView extends View {
    private static final String SHIFT = "\u21E7", BKSP = "\u232B", ENTER = "\u21B5",
            LANG = "\uD83C\uDF10", SYM = "?123", ABC = "ABC", MORE = "=\\<", BACK = "?12",
            SPACE = " ", SMALLER = "A\u2212", BIGGER = "A+", ALPHA = "\u25D0", MOVE = "\u21C5",
            CLOSE = "\u2715", PREVIEW = "preview";

    private static final String[][] EN = {
            {"q", "w", "e", "r", "t", "y", "u", "i", "o", "p"},
            {"a", "s", "d", "f", "g", "h", "j", "k", "l"},
            {SHIFT, "z", "x", "c", "v", "b", "n", "m", BKSP},
            {SYM, ",", LANG, SPACE, ".", ENTER}};
    private static final String[][] RU = {
            {"й", "ц", "у", "к", "е", "н", "г", "ш", "щ", "з", "х"},
            {"ф", "ы", "в", "а", "п", "р", "о", "л", "д", "ж", "э"},
            {SHIFT, "я", "ч", "с", "м", "и", "т", "ь", "б", "ю", BKSP},
            {SYM, ",", LANG, SPACE, ".", ENTER}};
    private static final String[][] NUMBERS = {
            {"1", "2", "3", "4", "5", "6", "7", "8", "9", "0"},
            {"@", "#", "$", "_", "&", "-", "+", "(", ")", "/"},
            {MORE, "*", "\"", "'", ":", ";", "!", "?", BKSP},
            {ABC, ",", LANG, SPACE, ".", ENTER}};
    private static final String[][] SYMBOLS = {
            {"~", "`", "|", "^", "=", "{", "}", "[", "]", "\\"},
            {"<", ">", "%", "€", "£", "¥", "°", "•", "№", "§"},
            {BACK, "×", "÷", "«", "»", "…", "—", "±", BKSP},
            {ABC, ",", LANG, SPACE, ".", ENTER}};

    private static final class Key {
        final String id;
        final RectF area = new RectF();
        Key(String id) { this.id = id; }
    }

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final List<Key> keys = new ArrayList<>();
    private final StringBuilder typed = new StringBuilder();
    private final SharedPreferences prefs;
    private CharacterSenderStrategy sender;

    private boolean russian, shift, capsLock, atTop;
    private int page; // 0 - буквы, 1 - цифры, 2 - символы
    private int heightPercent, opacity;
    private long lastShiftTap;

    // Один активный палец на клавишу; при быстром наборе второй палец завершает первую.
    private Key pressed;
    private int pointerId = -1;
    private boolean longPressUsed;

    private final Runnable repeatBackspace = new Runnable() {
        @Override
        public void run() {
            backspace();
            postDelayed(this, 60);
        }
    };
    private final Runnable longPress = () -> {
        if (pressed == null) return;
        String alt = alternative(pressed.id);
        if (alt == null) return;
        longPressUsed = true;
        type(alt);
    };

    public GameKeyboardView(Context context) {
        super(context);
        prefs = context.getSharedPreferences("game_keyboard", Context.MODE_PRIVATE);
        heightPercent = prefs.getInt("height", 55);
        opacity = prefs.getInt("opacity", 90);
        russian = prefs.getBoolean("russian", true);
        atTop = prefs.getBoolean("top", false);
        setElevation(3 * getResources().getDisplayMetrics().density);
        setOutlineProvider(null);
        setVisibility(GONE);
    }

    public void setCharacterSender(CharacterSenderStrategy sender) {
        this.sender = sender;
    }

    public boolean isOpen() {
        return getVisibility() == VISIBLE;
    }

    public void toggle() {
        if (isOpen()) hide();
        else show();
    }

    public void show() {
        typed.setLength(0);
        applyLayoutParams();
        setVisibility(VISIBLE);
        bringToFront();
    }

    public void hide() {
        release(false);
        setVisibility(GONE);
    }

    private void applyLayoutParams() {
        int screen = getResources().getDisplayMetrics().heightPixels;
        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, screen * heightPercent / 100);
        params.gravity = atTop ? Gravity.TOP : Gravity.BOTTOM;
        setLayoutParams(params);
    }

    @Override
    protected void onDetachedFromWindow() {
        release(false);
        super.onDetachedFromWindow();
    }

    private void build() {
        keys.clear();
        float w = getWidth(), h = getHeight();
        float bar = h * 0.14f, rowHeight = (h - bar) / 4f;

        // Верхняя панель: размер, прозрачность, положение, набранный текст, закрыть
        String[] tools = {SMALLER, BIGGER, ALPHA, MOVE};
        float toolWidth = w * 0.08f;
        for (int i = 0; i < tools.length; i++) add(tools[i], i * toolWidth, 0, toolWidth, bar);
        add(PREVIEW, tools.length * toolWidth, 0, w - (tools.length + 1) * toolWidth, bar);
        add(CLOSE, w - toolWidth, 0, toolWidth, bar);

        String[][] rows = page == 1 ? NUMBERS : page == 2 ? SYMBOLS : russian ? RU : EN;
        for (int r = 0; r < rows.length; r++) {
            float total = 0;
            for (String id : rows[r]) total += weight(id, r);
            float columns = rows[0].length;
            float unit = w / Math.max(columns, total);
            float x = (w - total * unit) / 2f;
            for (String id : rows[r]) {
                float width = weight(id, r) * unit;
                add(id, x, bar + r * rowHeight, width, rowHeight);
                x += width;
            }
        }
    }

    private float weight(String id, int row) {
        if (row == 3) {
            if (id.equals(SPACE)) return 4.5f;
            if (id.equals(SYM) || id.equals(ABC) || id.equals(ENTER)) return 1.5f;
            return 1f;
        }
        boolean side = id.equals(SHIFT) || id.equals(BKSP) || id.equals(MORE) || id.equals(BACK);
        if (!side) return 1f;
        return russian && page == 0 ? 1f : 1.5f;
    }

    private void add(String id, float x, float y, float w, float h) {
        Key key = new Key(id);
        key.area.set(x, y, x + w, y + h);
        keys.add(key);
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldW, int oldH) {
        build();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        int alpha = opacity * 255 / 100;
        canvas.drawColor((alpha << 24) | 0x101010);
        float gap = getResources().getDisplayMetrics().density * 2;
        for (Key key : keys) {
            boolean special = key.id.length() > 1 || key.id.equals(SPACE)
                    || key.id.equals(SHIFT) || key.id.equals(BKSP) || key.id.equals(ENTER);
            int color = key.id.equals(ENTER) ? 0x5B95F5
                    : key == pressed || (key.id.equals(SHIFT) && shift) ? 0x2E7D32
                    : special ? 0x2A2A2A : 0x3A3A3A;
            paint.setColor((alpha << 24) | color);
            RectF a = key.area;
            canvas.drawRoundRect(a.left + gap, a.top + gap, a.right - gap, a.bottom - gap,
                    gap * 4, gap * 4, paint);

            String label = label(key.id);
            paint.setColor(0xFFFFFFFF);
            paint.setTextAlign(Paint.Align.CENTER);
            paint.setTextSize(a.height() * 0.45f);
            if (key.id.equals(PREVIEW)) {
                // показываем конец строки, чтобы было видно, что печатается
                while (label.length() > 1 && paint.measureText(label) > a.width() - gap * 8) {
                    label = label.substring(1);
                }
            }
            canvas.drawText(label, a.centerX(),
                    a.centerY() - (paint.ascent() + paint.descent()) / 2, paint);

            String alt = alternative(key.id);
            if (alt != null) {
                paint.setTextSize(a.height() * 0.22f);
                paint.setColor(0xFFBBBBBB);
                canvas.drawText(alt, a.right - a.width() * 0.18f, a.top + a.height() * 0.3f, paint);
            }
        }
    }

    private String label(String id) {
        if (id.equals(PREVIEW)) return typed.toString();
        if (id.equals(SPACE)) return russian ? "Русский" : "English";
        if (id.equals(SHIFT) && capsLock) return "\u21EA";
        return shift && page == 0 && isLetter(id) ? id.toUpperCase() : id;
    }

    private boolean isLetter(String id) {
        return id.length() == 1 && Character.isLetter(id.charAt(0));
    }

    /** Долгое нажатие: цифры в верхнем ряду, ё и ъ. */
    private String alternative(String id) {
        if (page != 0) return null;
        if (id.equals("ь")) return "ъ";
        String[] top = russian ? RU[0] : EN[0];
        for (int i = 0; i < top.length && i < 10; i++) {
            if (top[i].equals(id)) {
                if (id.equals("е")) return "ё"; // цифра 5 есть на странице ?123
                return String.valueOf((i + 1) % 10);
            }
        }
        return null;
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        int index = event.getActionIndex();
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
            case MotionEvent.ACTION_POINTER_DOWN:
                release(true);
                press(find(event.getX(index), event.getY(index)), event.getPointerId(index));
                break;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_POINTER_UP:
                if (event.getPointerId(index) == pointerId) release(true);
                break;
            case MotionEvent.ACTION_CANCEL:
                release(false);
                break;
        }
        return true; // касания не должны попадать в игру
    }

    private Key find(float x, float y) {
        for (Key key : keys) if (key.area.contains(x, y)) return key;
        return null;
    }

    private void press(Key key, int id) {
        pressed = key;
        pointerId = id;
        longPressUsed = false;
        if (key == null) return;
        if (key.id.equals(BKSP)) {
            backspace();
            postDelayed(repeatBackspace, 400);
        } else if (alternative(key.id) != null) {
            postDelayed(longPress, 400);
        }
        invalidate();
    }

    private void release(boolean apply) {
        removeCallbacks(repeatBackspace);
        removeCallbacks(longPress);
        Key key = pressed;
        pressed = null;
        pointerId = -1;
        if (apply && key != null && !longPressUsed && !key.id.equals(BKSP)) click(key.id);
        invalidate();
    }

    private void click(String id) {
        switch (id) {
            case PREVIEW:
                return;
            case CLOSE:
                hide();
                return;
            case SMALLER:
                heightPercent = Math.max(35, heightPercent - 5);
                applyLayoutParams();
                break;
            case BIGGER:
                heightPercent = Math.min(80, heightPercent + 5);
                applyLayoutParams();
                break;
            case ALPHA:
                opacity = opacity <= 40 ? 100 : opacity - 20;
                break;
            case MOVE:
                atTop = !atTop;
                applyLayoutParams();
                break;
            case SHIFT:
                long now = System.currentTimeMillis();
                if (shift && !capsLock && now - lastShiftTap < 350) capsLock = true;
                else {
                    shift = !shift;
                    capsLock = false;
                }
                lastShiftTap = now;
                break;
            case LANG:
                russian = !russian;
                page = 0;
                break;
            case SYM:
            case BACK:
                page = 1;
                break;
            case MORE:
                page = 2;
                break;
            case ABC:
                page = 0;
                break;
            case ENTER:
                if (sender != null) sender.sendEnter();
                hide();
                return;
            default:
                type(shift && page == 0 ? id.toUpperCase() : id);
                if (!capsLock) shift = false;
        }
        prefs.edit().putInt("height", heightPercent).putInt("opacity", opacity)
                .putBoolean("russian", russian).putBoolean("top", atTop).apply();
        build();
        invalidate();
    }

    private void type(String text) {
        if (sender != null) sender.sendChar(text.charAt(0));
        typed.append(text);
        invalidate();
    }

    private void backspace() {
        if (sender != null) sender.sendBackspace();
        if (typed.length() > 0) typed.setLength(typed.length() - 1);
        invalidate();
    }
}
