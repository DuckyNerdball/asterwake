package dev.nxnative.android;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.text.InputFilter;
import android.view.KeyEvent;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import java.io.IOException;
import java.io.InputStream;
import java.util.List;

public final class MiiActivity extends Activity {
    private static final int IMPORT = 1;
    // Group and property indices in the translated arrays. A negative property is a standalone label.
    private static final int[][] LABELS = {
        {0, 2, -1}, {1, 3, -1}, {2, 4, -1}, {3, 5, -1},
        {7, 6, 0}, {8, 6, 1}, {9, 7, -1}, {10, 8, -1},
        {11, 9, 2}, {12, 9, 1}, {13, 9, 3},
        {14, 10, 2}, {15, 10, 1}, {16, 10, 4}, {17, 10, 5}, {18, 10, 6}, {19, 10, 7}, {20, 10, 8},
        {21, 11, 2}, {22, 11, 1}, {23, 11, 4}, {24, 11, 5}, {25, 11, 6}, {26, 11, 7}, {27, 11, 8},
        {28, 12, 2}, {29, 12, 4}, {30, 12, 8},
        {31, 13, 2}, {32, 13, 1}, {33, 13, 4}, {34, 13, 5}, {35, 13, 8},
        {36, 14, 1}, {37, 14, 2}, {38, 15, 2}, {39, 15, 4}, {40, 15, 8},
        {41, 16, 2}, {42, 16, 1}, {43, 16, 4}, {44, 16, 8},
        {45, 17, 2}, {46, 17, 4}, {47, 17, 9}, {48, 17, 8}
    };
    private byte[] draft;
    private EditText name;
    private boolean importing;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        PadFocus.watch(getWindow());
        if (state != null) draft = state.getByteArray("draft");
        if (draft == null) showList(); else showEditor();
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        if (draft != null) {
            readName();
            state.putByteArray("draft", draft);
        }
        super.onSaveInstanceState(state);
    }

    private LinearLayout page(String title) {
        FrameLayout frame = new FrameLayout(this);
        frame.setBackgroundColor(Ui.col(this, R.color.bn_bg));
        setContentView(frame);
        LinearLayout content = Ui.page(this, frame, 640);
        content.addView(Ui.header(this, Ui.back(this, v -> onBackPressed()), title, null));
        return content;
    }

    private void showList() {
        draft = null;
        name = null;
        LinearLayout page = page(Tx.s(R.string.mii_title));
        List<byte[]> miis = load();
        if (miis == null) {
            Ui.add(page, Ui.small(this, Tx.s(R.string.mii_file_error)), 12);
            return;
        }
        if (miis.size() < MiiStore.MAX) {
            LinearLayout tools = Ui.add(page, Ui.listCard(this), 12);
            tools.addView(new Ui.Setting(this, "➕", Tx.s(R.string.mii_new), v -> {
                draft = MiiStore.create(Tx.s(R.string.mii_default_name));
                showEditor();
            }).chevron(this).view);
            tools.addView(new Ui.Setting(this, "📂", Tx.s(R.string.mii_import), importing ? null : v -> pickImport())
                    .value(Tx.s(importing ? R.string.mii_importing : R.string.mii_import_hint)).chevron(this).view);
        }
        if (miis.isEmpty()) {
            Ui.add(page, Ui.small(this, Tx.s(R.string.mii_empty)), 12);
            return;
        }
        LinearLayout entries = Ui.add(page, Ui.listCard(this), 12);
        for (byte[] mii : miis) {
            entries.addView(new Ui.Setting(this, "👤", MiiStore.name(mii), v -> actions(mii, miis.size() < MiiStore.MAX))
                    .chevron(this).view);
        }
    }

    private void actions(byte[] mii, boolean space) {
        String[] choices = space
                ? new String[] {Tx.s(R.string.mii_edit), Tx.s(R.string.mii_duplicate), Tx.s(R.string.common_remove)}
                : new String[] {Tx.s(R.string.mii_edit), Tx.s(R.string.common_remove)};
        new PadFocus.Builder(this).setTitle(MiiStore.name(mii)).setItems(choices, (d, which) -> {
            if (which == 0) {
                draft = mii.clone();
                showEditor();
            } else if (space && which == 1) {
                String original = MiiStore.name(mii);
                int end = Math.min(MiiStore.NAME_MAX - 2, original.length());
                if (end > 0 && Character.isHighSurrogate(original.charAt(end - 1))) end--;
                byte[] copy = MiiStore.duplicate(mii, original.substring(0, end) + " 2");
                if (put(copy)) showList();
            } else {
                Ui.confirmDanger(this, Tx.s(R.string.mii_remove_question, MiiStore.name(mii)), null,
                        Tx.s(R.string.common_remove), () -> {
                            List<byte[]> list = load();
                            if (list == null) return;
                            int index = MiiStore.index(list, mii);
                            if (index >= 0) {
                                list.remove(index);
                                if (save(list)) showList();
                            }
                        });
            }
        }).setNegativeButton(Tx.s(R.string.common_cancel), null).show();
    }

    private void showEditor() {
        LinearLayout page = page(Tx.s(R.string.mii_edit));
        LinearLayout card = Ui.add(page, Ui.card(this), 12);
        name = new EditText(this);
        name.setSingleLine();
        name.setFilters(new InputFilter[] {new InputFilter.LengthFilter(MiiStore.NAME_MAX)});
        name.setHint(Tx.s(R.string.settings_name));
        name.setText(MiiStore.name(draft));
        card.addView(name);
        Ui.add(card, Ui.button(this, Tx.s(R.string.mii_save), Ui.Kind.PRIMARY, v -> {
            readName();
            if (MiiStore.name(draft).isEmpty()) toast(R.string.mii_name_required);
            else if (put(draft)) showList();
        }), 8);
        String[] parts = Tx.arr(R.array.mii_parts), properties = Tx.arr(R.array.mii_properties);
        for (int[] field : LABELS) {
            int offset = 38 + field[0];
            String part = parts[field[1]];
            String label = field[2] < 0 ? part : Tx.s(R.string.mii_field, part, properties[field[2]]);
            addField(card, label, offset);
        }
    }

    private void addField(LinearLayout card, String label, int offset) {
        byte[] edited = draft;
        TextView text = Ui.small(this, fieldValue(label, MiiStore.get(edited, offset)));
        Ui.add(card, text, 8);
        SeekBar slider = new SeekBar(this);
        slider.setContentDescription(label);
        slider.setMin(MiiStore.min(offset));
        slider.setMax(MiiStore.max(offset));
        slider.setProgress(MiiStore.get(edited, offset));
        slider.setKeyProgressIncrement(1);
        slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar bar, int value, boolean fromUser) {
                MiiStore.set(edited, offset, value);
                text.setText(fieldValue(label, value));
            }
            @Override public void onStartTrackingTouch(SeekBar bar) {}
            @Override public void onStopTrackingTouch(SeekBar bar) {}
        });
        card.addView(slider);
    }

    private String fieldValue(String label, int value) {
        return Tx.s(R.string.mii_field_value, label, value);
    }

    private void readName() {
        if (name != null) MiiStore.rename(draft, name.getText().toString().trim());
    }

    @Override public boolean dispatchKeyEvent(KeyEvent event) {
        if (!PadFocus.isBack(event.getKeyCode())) return super.dispatchKeyEvent(event);
        if (event.getAction() == KeyEvent.ACTION_UP && !event.isCanceled()) onBackPressed();
        return true;
    }

    @Override public void onBackPressed() {
        if (draft == null) finish(); else showList();
    }

    private List<byte[]> load() {
        try { return MiiStore.load(getFilesDir()); }
        catch (IOException e) { toast(R.string.mii_file_error); return null; }
    }

    private boolean save(List<byte[]> miis) {
        try { MiiStore.save(getFilesDir(), miis); return true; }
        catch (IOException e) { toast(R.string.mii_file_error); return false; }
    }

    private boolean put(byte[] mii) {
        List<byte[]> miis = load();
        if (miis == null) return false;
        int i = MiiStore.index(miis, mii);
        if (i >= 0) miis.set(i, mii);
        else if (miis.size() < MiiStore.MAX) miis.add(mii);
        else { toast(R.string.mii_full); return false; }
        return save(miis);
    }

    private void pickImport() {
        startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                .setType("*/*"), IMPORT);
    }

    @Override protected void onActivityResult(int request, int result, Intent response) {
        super.onActivityResult(request, result, response);
        if (request != IMPORT || result != RESULT_OK || response == null || response.getData() == null) return;
        Uri uri = response.getData();
        importing = true;
        showList();
        new Thread(() -> {
            List<byte[]> found;
            try (InputStream input = getContentResolver().openInputStream(uri)) {
                found = input == null ? null : MiiImport.read(input);
            } catch (IOException | SecurityException e) {
                found = null;
            }
            List<byte[]> resultMiis = found;
            runOnUiThread(() -> finishImport(resultMiis));
        }, "mii-import").start();
    }

    private void finishImport(List<byte[]> found) {
        if (isDestroyed() || isFinishing()) return;
        importing = false;
        if (found == null) toast(R.string.mii_import_error);
        else {
            List<byte[]> miis = load();
            if (miis != null) {
                int before = miis.size();
                for (byte[] mii : found) {
                    if (miis.size() == MiiStore.MAX) break;
                    if (MiiStore.index(miis, mii) < 0) miis.add(mii);
                }
                int added = miis.size() - before;
                if (added == 0 || save(miis)) {
                    Toast.makeText(this, Tx.s(R.string.mii_import_result, added), Toast.LENGTH_LONG).show();
                }
            }
        }
        if (draft == null) showList();
    }

    private void toast(int id) { Toast.makeText(this, Tx.s(id), Toast.LENGTH_LONG).show(); }
}
