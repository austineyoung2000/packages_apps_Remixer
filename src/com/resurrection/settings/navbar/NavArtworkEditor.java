// SPDX-License-Identifier: Apache-2.0
package com.resurrection.settings.navbar;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.ImageDecoder;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.util.Base64;
import android.view.Gravity;
import android.view.View;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import com.android.internal.policy.RrNavButton.Art;
import com.android.settings.R;
import com.resurrection.settings.charging.ChargingUi;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Objects;

final class NavArtworkEditor {
    private static final int PICK = 5400;
    private static final int[] LABELS = {R.string.rr_nav_art_back,
            R.string.rr_nav_art_home, R.string.rr_nav_art_recents};
    private final Activity mHost;
    private final ChargingUi mUi;
    private final NavBarStageView mStage;
    private final Runnable mChanged;
    private final TextView[] mTabs = new TextView[3];
    private final Art[] mArt = new Art[3];
    private final String[] mSaved = new String[3];
    private final String[] mPng = new String[3];
    private final TextView mSize, mPick, mReset;
    private final SeekBar mSlider;
    private final Switch mColors;
    private int mSlot;
    private boolean mLoading;

    NavArtworkEditor(Activity host, LinearLayout root, NavBarStageView stage, ChargingUi ui,
            Bundle state, Runnable changed) {
        mHost = host;
        mStage = stage;
        mUi = ui;
        mChanged = changed;
        if (state != null) mSlot = Math.max(0, Math.min(2, state.getInt("rr_art_slot", 0)));
        TextView title = new TextView(host);
        title.setText(R.string.rr_nav_art_title);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setTextColor(ui.accent);
        title.setTextSize(16);
        root.addView(title);
        TextView hint = new TextView(host);
        hint.setText(R.string.rr_nav_art_hint);
        hint.setTextSize(13);
        hint.setPadding(0, dp(4), 0, dp(8));
        root.addView(hint);
        LinearLayout tabs = row(root);
        for (int i = 0; i < 3; i++) {
            String key = Art.key(i);
            mSaved[i] = Settings.Secure.getString(host.getContentResolver(), key);
            String value = state != null && state.containsKey(key) ? state.getString(key) : mSaved[i];
            set(i, value);
            final int slot = i;
            mTabs[i] = chip(tabs, LABELS[i]);
            mTabs[i].setOnClickListener(v -> {
                mSlot = slot;
                refresh();
            });
        }
        LinearLayout actions = row(root);
        mPick = chip(actions, R.string.rr_nav_art_choose);
        mPick.setOnClickListener(v -> {
            Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT)
                    .addCategory(Intent.CATEGORY_OPENABLE).setType("image/*")
                    .putExtra(Intent.EXTRA_MIME_TYPES,
                            new String[]{"image/png", "image/webp", "image/jpeg"});
            try {
                host.startActivityForResult(intent, PICK + mSlot);
            } catch (ActivityNotFoundException e) {
                Toast.makeText(host, R.string.rr_nav_art_pick_failed, Toast.LENGTH_SHORT).show();
            }
        });
        mReset = chip(actions, R.string.rr_nav_art_reset);
        mReset.setOnClickListener(v -> {
            set(mSlot, null);
            refresh();
            mChanged.run();
        });
        mSize = new TextView(host);
        root.addView(mSize);
        mSlider = new SeekBar(host);
        mSlider.setMin(40);
        mSlider.setMax(95);
        mSlider.setMinimumHeight(dp(48));
        mSlider.setContentDescription(host.getString(R.string.rr_nav_art_size_label));
        root.addView(mSlider);
        mSlider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar bar, int progress, boolean user) {
                if (!user || mArt[mSlot] == null) return;
                mArt[mSlot].percent = progress;
                mSize.setText(host.getString(R.string.rr_nav_art_size, progress));
                mStage.invalidate();
                mChanged.run();
            }
            @Override public void onStartTrackingTouch(SeekBar bar) {}
            @Override public void onStopTrackingTouch(SeekBar bar) {}
        });
        mColors = new Switch(host);
        mColors.setText(R.string.rr_nav_art_colors);
        mColors.setMinHeight(dp(48));
        mColors.setOnClickListener(v -> {
            if (mArt[mSlot] == null) return;
            mArt[mSlot].originalColors = mColors.isChecked();
            mStage.invalidate();
            mChanged.run();
        });
        root.addView(mColors);
        refresh();
    }

    private int dp(int value) {
        return Math.round(value * mUi.density);
    }

    private LinearLayout row(LinearLayout root) {
        HorizontalScrollView scroller = new HorizontalScrollView(mHost);
        LinearLayout row = new LinearLayout(mHost);
        scroller.addView(row);
        root.addView(scroller);
        return row;
    }

    private TextView chip(LinearLayout row, int label) {
        TextView item = mUi.chip(mHost, mHost.getText(label), true);
        item.setGravity(Gravity.CENTER);
        item.getLayoutParams().height = dp(48);
        item.setBackground(mUi.shape(0x99000000, 0, 14, 0));
        row.addView(item);
        return item;
    }

    private void set(int slot, String value) {
        mArt[slot] = Art.decode(value);
        mPng[slot] = mArt[slot] == null ? null : value.substring(value.lastIndexOf(':') + 1);
    }

    private void refresh() {
        for (int i = 0; i < 3; i++) {
            mTabs[i].setBackground(mSlot == i
                    ? mUi.shape(mUi.deep, mUi.accent, 14, 1)
                    : mUi.shape(0x99000000, 0, 14, 0));
            mTabs[i].setSelected(mSlot == i);
        }
        Art art = mArt[mSlot];
        mPick.setEnabled(!mLoading);
        mPick.setText(art == null ? R.string.rr_nav_art_choose : R.string.rr_nav_art_replace);
        int visibility = art == null ? View.GONE : View.VISIBLE;
        mReset.setVisibility(visibility);
        mReset.setEnabled(!mLoading);
        mSlider.setVisibility(visibility);
        mSize.setVisibility(visibility);
        mColors.setVisibility(visibility);
        if (art != null) {
            mSize.setText(mHost.getString(R.string.rr_nav_art_size, art.percent));
            mSlider.setProgress(art.percent);
            mColors.setChecked(art.originalColors);
        }
        mStage.setArtwork(mArt);
    }

    void result(int request, int result, Intent data) {
        int slot = request - PICK;
        if (slot < 0 || slot >= 3 || result != Activity.RESULT_OK || data == null) return;
        Uri uri = data.getData();
        if (uri == null || !ContentResolver.SCHEME_CONTENT.equals(uri.getScheme())) return;
        mLoading = true;
        refresh();
        mChanged.run();
        Context app = mHost.getApplicationContext();
        java.util.concurrent.ForkJoinPool.commonPool().execute(() -> {
            String encoded = null;
            try {
                encoded = thumbnail(app, uri);
            } catch (IOException | RuntimeException ignored) {
                // Keep the previous selection on a bad image or revoked grant.
            }
            String value = encoded;
            mHost.runOnUiThread(() -> {
                if (mHost.isFinishing() || mHost.isDestroyed()) return;
                mLoading = false;
                if (value == null) {
                    Toast.makeText(mHost, R.string.rr_nav_art_invalid, Toast.LENGTH_SHORT).show();
                } else {
                    set(slot, value);
                    mSlot = slot;
                }
                refresh();
                mChanged.run();
            });
        });
    }

    // Import once with the picker's temporary read grant. Only a small PNG goes to
    // the current user's secure settings. Neither renderer opens the source URI.
    private static String thumbnail(Context context, Uri uri) throws IOException {
        ImageDecoder.Source source = ImageDecoder.createSource(context.getContentResolver(), uri);
        Bitmap image = ImageDecoder.decodeBitmap(source, (decoder, info, src) -> {
            int w = info.getSize().getWidth(), h = info.getSize().getHeight();
            String mime = info.getMimeType();
            if (!"image/png".equals(mime) && !"image/jpeg".equals(mime)
                    && !"image/webp".equals(mime)) throw new IllegalArgumentException();
            if (info.isAnimated() || w < 1 || h < 1 || (long) w * h > 64_000_000L
                    || Math.max(w, h) > 16384) throw new IllegalArgumentException();
            decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
            decoder.setTargetSampleSize((Math.max(w, h) + 511) / 512);
        });
        int w = image.getWidth(), h = image.getHeight();
        int left = w, top = h, right = -1, bottom = -1;
        int[] pixels = new int[w];
        for (int y = 0; y < h; y++) {
            image.getPixels(pixels, 0, w, 0, y, w, 1);
            for (int x = 0; x < w; x++) {
                if ((pixels[x] >>> 24) == 0) continue;
                left = Math.min(x, left);
                top = Math.min(y, top);
                right = Math.max(x, right);
                bottom = y;
            }
        }
        if (right < left) return null;
        Bitmap crop = Bitmap.createBitmap(image, left, top, right - left + 1, bottom - top + 1);
        for (int side : new int[]{160, 128, 96, 72, 48, 32}) {
            float scale = Math.min(1f, (float) side / Math.max(crop.getWidth(), crop.getHeight()));
            Bitmap resized = Bitmap.createScaledBitmap(crop,
                    Math.max(1, Math.round(crop.getWidth() * scale)),
                    Math.max(1, Math.round(crop.getHeight() * scale)), true);
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            if (!resized.compress(Bitmap.CompressFormat.PNG, 100, bytes)) return null;
            if (bytes.size() <= 12000) {
                return "75:1:" + Base64.encodeToString(bytes.toByteArray(), Base64.NO_WRAP);
            }
        }
        return null;
    }

    void save(Bundle state) {
        state.putInt("rr_art_slot", mSlot);
        for (int i = 0; i < 3; i++) state.putString(Art.key(i), value(i));
    }

    private String value(int i) {
        Art art = mArt[i];
        return art == null ? null : art.percent + (art.originalColors ? ":1:" : ":0:") + mPng[i];
    }

    boolean loading() { return mLoading; }

    boolean changed() {
        for (int i = 0; i < 3; i++) {
            if (mArt[i] == null) {
                if (mSaved[i] != null) return true;
            } else {
                String header = mArt[i].percent + (mArt[i].originalColors ? ":1:" : ":0:");
                if (mSaved[i] == null || !mSaved[i].startsWith(header)
                        || mSaved[i].length() != header.length() + mPng[i].length()
                        || !mSaved[i].endsWith(mPng[i])) return true;
            }
        }
        return false;
    }

    boolean apply() {
        for (int i = 0; i < 3; i++) {
            String value = value(i);
            if (!Objects.equals(value, mSaved[i])) {
                try {
                    if (!Settings.Secure.putString(mHost.getContentResolver(), Art.key(i), value)) {
                        return false;
                    }
                } catch (IllegalArgumentException | SecurityException e) {
                    return false;
                }
                mSaved[i] = value;
            }
        }
        return true;
    }
}
