package com.example.mir2tester;

import android.graphics.Bitmap;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Loads real original ChrSel/Prguse libraries from the fixed local client directory. */
public final class Mir2UiAssets {
    private final Mir2WixWilReader chrSel;
    private final Mir2WixWilReader prgUse;
    private final Mir2WixWilReader prgUse2;
    private final Mir2WixWilReader ui3;
    private final String sourceSummary;

    private Mir2UiAssets(Mir2WixWilReader chrSel, Mir2WixWilReader prgUse,
                         Mir2WixWilReader prgUse2, Mir2WixWilReader ui3, String summary) {
        this.chrSel = chrSel;
        this.prgUse = prgUse;
        this.prgUse2 = prgUse2;
        this.ui3 = ui3;
        this.sourceSummary = summary;
    }

    public static Mir2UiAssets load() throws IOException {
        File root = new File("/storage/emulated/0/mir2");
        if (!root.isDirectory()) throw new IOException("素材根目录不存在：/storage/emulated/0/mir2");
        Loaded chr = loadLibrary(root, "chrsel", 272);
        Loaded prg = loadLibrary(root, "prguse", 380);
        // Selection resources are independent of the login UI library. Keep them
        // optional so a missing Prguse2/ui3 never disables the working login screen.
        Loaded prg2 = loadOptionalLibrary(root, "prguse2", 287);
        Loaded ui = loadOptionalLibrary(root, "ui3", 0);
        String summary = "ChrSel " + chr.reader.imageCount() + " 张 / Prguse " + prg.reader.imageCount()
                + " 张 / Prguse2 " + (prg2 == null ? "未找到" : prg2.reader.imageCount() + " 张")
                + " / ui3 " + (ui == null ? "未找到" : ui.reader.imageCount() + " 张")
                + "；来源 " + chr.directory + "、" + prg.directory;
        return new Mir2UiAssets(chr.reader, prg.reader,
                prg2 == null ? null : prg2.reader, ui == null ? null : ui.reader, summary);
    }

    private static Loaded loadOptionalLibrary(File root, String base, int requiredIndex) {
        try { return loadLibrary(root, base, requiredIndex); }
        catch (IOException ignored) { return null; }
    }

    private static final class Loaded {
        final Mir2WixWilReader reader;
        final String directory;
        Loaded(Mir2WixWilReader r, String d) { reader = r; directory = d; }
    }

    private static Loaded loadLibrary(File root, String base, int requiredIndex) throws IOException {
        List<File> dirs = new ArrayList<>();
        dirs.add(root);
        StringBuilder rejected = new StringBuilder();
        for (int i = 0; i < dirs.size(); i++) {
            File dir = dirs.get(i);
            File[] children = dir.listFiles();
            if (children == null) continue;
            File wzx = null, wzl = null, wix = null, wil = null;
            for (File child : children) {
                if (child.isDirectory()) {
                    if (dirs.size() < 20000) dirs.add(child);
                    continue;
                }
                String name = child.getName().toLowerCase(Locale.ROOT);
                if (name.equals(base + ".wzx")) wzx = child;
                else if (name.equals(base + ".wzl")) wzl = child;
                else if (name.equals(base + ".wix")) wix = child;
                else if (name.equals(base + ".wil")) wil = child;
            }

            // Shanda WZL/WZX is preferred when present; WIL/WIX remains a
            // compatibility path for ten-year client distributions using it.
            if (wzx != null && wzl != null) {
                if (wzx.length() < 48 || wzl.length() < 16) {
                    rejected.append(dir.getAbsolutePath()).append(" [WZX=").append(wzx.length())
                            .append(" bytes, WZL=").append(wzl.length()).append(" bytes]; ");
                } else if (isGitLfsPointer(wzl)) {
                    rejected.append(dir.getAbsolutePath()).append(" [WZL 是 Git LFS 指针文件]; ");
                } else {
                    try {
                        Mir2WixWilReader reader = Mir2WixWilReader.openWzlWzx(
                                readAll(wzx), wzl, Mir2Palette.rgba());
                        if (reader.imageCount() > requiredIndex)
                            return new Loaded(reader, dir.getAbsolutePath() + " (WZL/WZX)");
                        rejected.append(dir.getAbsolutePath()).append(" [WZL 图片索引不足：")
                                .append(reader.imageCount()).append("]; ");
                    } catch (Exception e) {
                        rejected.append(dir.getAbsolutePath()).append(" [WZL/WZX: ")
                                .append(e.getMessage()).append("]; ");
                    }
                }
            }

            if (wix == null || wil == null) continue;
            if (wix.length() < 48 || wil.length() < 1080) {
                rejected.append(dir.getAbsolutePath()).append(" [WIX=").append(wix.length())
                        .append(" bytes, WIL=").append(wil.length()).append(" bytes]; ");
                continue;
            }
            if (isGitLfsPointer(wil)) {
                rejected.append(dir.getAbsolutePath()).append(" [WIL 是 Git LFS 指针文件]; ");
                continue;
            }
            try {
                byte[] wixBytes = readAll(wix);
                Mir2WixWilReader reader = Mir2WixWilReader.open(wixBytes, wil, Mir2Palette.rgba());
                if (reader.imageCount() <= requiredIndex) {
                    rejected.append(dir.getAbsolutePath()).append(" [WIL 图片索引不足：")
                            .append(reader.imageCount()).append("]; ");
                    continue;
                }
                return new Loaded(reader, dir.getAbsolutePath() + " (WIL/WIX)");
            } catch (Exception e) {
                rejected.append(dir.getAbsolutePath()).append(" [").append(e.getMessage()).append("]; ");
            }
        }
        String label = base.equals("chrsel") ? "ChrSel" : "Prguse";
        throw new IOException("未找到可解码的原版 " + label + " 资源（需要图片索引 " + requiredIndex
                + "）。请检查同目录 WZL/WZX 或 WIL/WIX 文件对。检查结果："
                + (rejected.length() == 0 ? "目录中没有可用的成对资源文件" : rejected.toString()));
    }

    private static boolean isGitLfsPointer(File file) throws IOException {
        byte[] head = new byte[(int)Math.min(64L, file.length())];
        try (FileInputStream in = new FileInputStream(file)) {
            int n = in.read(head);
            if (n <= 0) return false;
            String text = new String(head, 0, n, StandardCharsets.US_ASCII);
            return text.startsWith("version https://git-lfs.github.com/spec/v1");
        }
    }

    private static byte[] readAll(File file) throws IOException {
        try (FileInputStream in = new FileInputStream(file);
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[32768];
            int n;
            while ((n = in.read(buffer)) != -1) out.write(buffer, 0, n);
            return out.toByteArray();
        }
    }

    public Bitmap chrSel(int index) throws IOException { return chrSel.decode(index); }
    public Bitmap prgUse(int index) throws IOException { return prgUse.decode(index); }
    public Bitmap prgUse2(int index) throws IOException {
        if (prgUse2 == null) throw new IOException("Prguse2.wil/.wix 未加载");
        return prgUse2.decode(index);
    }
    public Bitmap ui3(int index) throws IOException {
        if (ui3 == null) throw new IOException("ui3.wil/.wix 未加载");
        return ui3.decode(index);
    }
    public boolean hasPrgUse2() { return prgUse2 != null; }
    public boolean hasUi3() { return ui3 != null; }
    public int chrSelCount() { return chrSel.imageCount(); }
    public int prgUseCount() { return prgUse.imageCount(); }
    public String sourceSummary() { return sourceSummary; }
}
