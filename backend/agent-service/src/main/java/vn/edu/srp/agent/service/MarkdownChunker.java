package vn.edu.srp.agent.service;

import java.util.ArrayList;
import java.util.List;
import vn.edu.srp.agent.dto.Chunk;

/**
 * Cat file .md theo tieu de #/##/###; doan dai cat tiep ~800 token (3.200 ky tu), chong lap 400.
 * Bo BOM dau file; dong '#' nam trong khoi code ``` / ~~~ la noi dung, khong phai tieu de.
 */
public final class MarkdownChunker {

    static final int MAX = 3200;
    static final int OVERLAP = 400;

    private MarkdownChunker() {}

    public static List<Chunk> chunk(String markdown) {
        List<Chunk> out = new ArrayList<>();
        String[] path = new String[3];
        StringBuilder buf = new StringBuilder();
        String md = markdown.startsWith("\uFEFF") ? markdown.substring(1) : markdown;
        String rao = null;   // ``` hoac ~~~ dang mo
        for (String line : md.replace("\r\n", "\n").split("\n")) {
            String t = line.stripLeading();
            if (rao != null || t.startsWith("```") || t.startsWith("~~~")) {
                // Trong khoi code (ke ca dong rao): moi dong la noi dung.
                if (rao == null) rao = t.substring(0, 3);
                else if (t.startsWith(rao)) rao = null;
                buf.append(line).append('\n');
                continue;
            }
            int level = line.startsWith("### ") ? 3 : line.startsWith("## ") ? 2 : line.startsWith("# ") ? 1 : 0;
            if (level > 0) {
                flush(out, path, buf);
                path[level - 1] = line.substring(level + 1).strip();
                for (int i = level; i < 3; i++) path[i] = null;
            } else {
                buf.append(line).append('\n');
            }
        }
        flush(out, path, buf);
        return out;
    }

    private static void flush(List<Chunk> out, String[] path, StringBuilder buf) {
        String text = buf.toString().strip();
        buf.setLength(0);
        if (text.isEmpty()) return;
        String heading = String.join(" › ", java.util.Arrays.stream(path).filter(p -> p != null && !p.isBlank()).toList());
        if (heading.isEmpty()) heading = "Chung";
        for (int start = 0; start < text.length(); start += MAX - OVERLAP) {
            out.add(new Chunk(heading, text.substring(start, Math.min(text.length(), start + MAX))));
            if (start + MAX >= text.length()) break;
        }
    }
}
