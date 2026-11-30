package vn.edu.srp.agent.service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.text.Normalizer;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.edu.srp.agent.config.AgentProperties;
import vn.edu.srp.agent.exception.AgentException;
import vn.edu.srp.agent.config.AiBeans;
import vn.edu.srp.agent.dto.Chunk;

@Service
public class KnowledgeService {
    private static final Logger log = LoggerFactory.getLogger(KnowledgeService.class);
    private static final int VECTOR_DIMENSIONS = 768;
    private static final Set<String> LEXICAL_STOP_WORDS = Set.of(
            "va", "cua", "cho", "toi", "ban", "nay", "nao", "nhu", "ve", "co", "khong", "dang",
            "duoc", "mot", "nhung", "cac", "theo", "tu", "trong", "den", "de", "voi", "xin", "hoi",
            "may", "gio", "mo");

    /** Tach rieng de test dung vector gia, khong goi API embedding that (bean that o AiBeans). */
    @FunctionalInterface
    public interface Embedder { List<float[]> embed(List<String> texts); }

    public record SearchHit(String headingPath, String content, double score) {}

    private record LexicalChunk(String headingPath, String content) {}

    private final JdbcTemplate jdbc;
    private final Embedder embedder;
    private final AgentProperties props;
    private final String embeddingApiKey;

    public KnowledgeService(JdbcTemplate jdbc, Embedder embedder, AgentProperties props,
                            @Value("${AGENT_EMBEDDING_API_KEY:}") String embeddingApiKey) {
        this.jdbc = jdbc;
        this.embedder = embedder;
        this.props = props;
        this.embeddingApiKey = embeddingApiKey;
    }

    private boolean embeddingConfigured() {
        return embeddingApiKey != null && !embeddingApiKey.isBlank();
    }

    /** Tao vector cho TOAN BO file truoc; thanh cong moi thay kho trong mot transaction. */
    @Transactional
    public Map<String, Object> replace(String fileName, String content, String uploadedBy) {
        List<Chunk> chunks = MarkdownChunker.chunk(content == null ? "" : content);
        if (chunks.isEmpty()) throw new AgentException(HttpStatus.BAD_REQUEST, "File không có nội dung nào để nạp.");
        List<float[]> vectors = new ArrayList<>();
        String embeddingMode = embeddingConfigured() ? "REMOTE" : "LOCAL";
        if (embeddingConfigured()) {
            for (int i = 0; i < chunks.size(); i += 50) {
                vectors.addAll(embedder.embed(chunks.subList(i, Math.min(chunks.size(), i + 50)).stream()
                        .map(c -> c.headingPath() + "\n" + c.content()).toList()));
            }
        } else {
            // Cot zero chi de thoa rang buoc vector(768); LOCAL khong bao gio dung vector nay de xep hang.
            log.warn("Khong co khoa embedding, nap kho tri thuc o che do lexical fallback.");
            for (int i = 0; i < chunks.size(); i++) vectors.add(new float[VECTOR_DIMENSIONS]);
        }
        if (vectors.size() != chunks.size()) throw invalidEmbedding();
        if (embeddingConfigured()) vectors.forEach(KnowledgeService::validateEmbedding);
        String tenFile = cat(fileName, 200);
        UUID version = UUID.randomUUID();
        jdbc.update("INSERT INTO knowledge_version (id, file_name, uploaded_by, chunk_count, embedding_mode, active) VALUES (?, ?, ?, ?, ?, FALSE)",
                version, tenFile, uploadedBy, chunks.size(), embeddingMode);
        for (int i = 0; i < chunks.size(); i++) {
            jdbc.update("INSERT INTO knowledge_chunk (id, version_id, heading_path, content, embedding) VALUES (?, ?, ?, ?, ?::public.vector)",
                    UUID.randomUUID(), version, cat(chunks.get(i).headingPath(), 500), chunks.get(i).content(), literal(vectors.get(i)));
        }
        jdbc.update("DELETE FROM knowledge_chunk WHERE version_id <> ?", version);
        jdbc.update("UPDATE knowledge_version SET active = FALSE WHERE active AND id <> ?", version);
        jdbc.update("UPDATE knowledge_version SET active = TRUE WHERE id = ?", version);
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("versionId", version);
        m.put("fileName", tenFile);
        m.put("chunkCount", chunks.size());
        return m;
    }

    /** Cau hoi rong → rong; kho LOCAL hoac thieu key dung lexical fallback, kho REMOTE dung vector search. */
    public List<SearchHit> search(String q) {
        if (q == null || q.isBlank()) return List.of();
        String mode = jdbc.query("SELECT embedding_mode FROM knowledge_version WHERE active", rs -> rs.next() ? rs.getString(1) : null);
        if (!embeddingConfigured() || !"REMOTE".equalsIgnoreCase(mode)) return lexicalSearch(q);
        float[] v;
        try {
            v = embedder.embed(List.of(q)).get(0);
            validateEmbedding(v);
        } catch (RuntimeException e) {
            log.warn("Embedding cau hoi loi: {}", e.getClass().getSimpleName());
            throw new AgentException(HttpStatus.SERVICE_UNAVAILABLE, "Chưa tìm được trong kho tri thức, thử lại sau.");
        }
        return jdbc.query("""
                SELECT heading_path, content, 1 - (embedding OPERATOR(public.<=>) ?::public.vector) AS score
                FROM knowledge_chunk c JOIN knowledge_version k ON k.id = c.version_id
                WHERE k.active ORDER BY embedding OPERATOR(public.<=>) ?::public.vector LIMIT ?""",
                (rs, i) -> new SearchHit(rs.getString(1), rs.getString(2), rs.getDouble(3)),
                literal(v), literal(v), props.knowledgeTopK())
                .stream().filter(h -> h.score() >= props.knowledgeMinScore()).toList();
    }

    private List<SearchHit> lexicalSearch(String q) {
        Set<String> terms = terms(q);
        // Một từ đơn như "thu" không đủ ngữ cảnh để trích một đoạn nội quy làm câu trả lời.
        if (terms.size() < 2) return List.of();
        List<LexicalChunk> chunks = jdbc.query("""
                SELECT c.heading_path, c.content
                FROM knowledge_chunk c JOIN knowledge_version v ON v.id = c.version_id
                WHERE v.active
                """, (rs, i) -> new LexicalChunk(rs.getString(1), rs.getString(2)));
        double minScore = props.knowledgeMinScore();
        return chunks.stream().map(c -> {
                    Set<String> haystack = terms(c.headingPath() + " " + c.content());
                    long matched = terms.stream().filter(haystack::contains).count();
                    return Map.entry(c, (double) matched / terms.size());
                })
                .filter(e -> e.getValue() >= minScore)
                .sorted(Map.Entry.<LexicalChunk, Double>comparingByValue(Comparator.reverseOrder()))
                .limit(props.knowledgeTopK())
                .map(e -> new SearchHit(e.getKey().headingPath(), e.getKey().content(), e.getValue()))
                .toList();
    }

    private static Set<String> terms(String value) {
        // Giữ nguyên dấu trong từ khóa: bỏ dấu sẽ làm nhập nhằng các từ khác nghĩa như "thu/thú" và "kỳ/ký".
        String normalized = Normalizer.normalize(value == null ? "" : value, Normalizer.Form.NFC)
                .toLowerCase(Locale.ROOT);
        Set<String> out = new HashSet<>();
        for (String word : normalized.split("[^\\p{L}\\p{M}\\p{Nd}]+")) {
            String plain = Normalizer.normalize(word, Normalizer.Form.NFD).replaceAll("\\p{M}+", "");
            if (plain.length() >= 2 && !LEXICAL_STOP_WORDS.contains(plain)) out.add(word);
        }
        return out;
    }

    public Map<String, Object> overview() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("current", jdbc.queryForList("SELECT id, file_name, uploaded_by, uploaded_at, chunk_count, embedding_mode FROM knowledge_version WHERE active"));
        m.put("history", jdbc.queryForList("SELECT id, file_name, uploaded_by, uploaded_at, chunk_count, embedding_mode, active FROM knowledge_version ORDER BY uploaded_at DESC LIMIT 20"));
        return m;
    }

    private static String cat(String s, int max) {
        return s != null && s.length() > max ? s.substring(0, max) : s;
    }

    private static String literal(float[] v) {
        StringBuilder sb = new StringBuilder("[");
        for (int i = 0; i < v.length; i++) { if (i > 0) sb.append(','); sb.append(v[i]); }
        return sb.append(']').toString();
    }

    private static AgentException invalidEmbedding() {
        return new AgentException(HttpStatus.BAD_GATEWAY, "Dịch vụ embedding trả dữ liệu không hợp lệ. Kho tri thức hiện tại được giữ nguyên.");
    }

    private static void validateEmbedding(float[] vector) {
        if (vector == null || vector.length != VECTOR_DIMENSIONS) throw invalidEmbedding();
        boolean nonzero = false;
        for (float value : vector) {
            if (!Float.isFinite(value)) throw invalidEmbedding();
            nonzero |= value != 0;
        }
        if (!nonzero) throw invalidEmbedding();
    }
}
