package vn.edu.srp.agent.knowledge;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.edu.srp.agent.config.AgentProperties;
import vn.edu.srp.agent.web.AgentException;

@Service
public class KnowledgeService {
    private static final Logger log = LoggerFactory.getLogger(KnowledgeService.class);

    /** Tach rieng de test dung vector gia, khong goi API embedding that (bean that o AiBeans). */
    @FunctionalInterface
    public interface Embedder { List<float[]> embed(List<String> texts); }

    public record SearchHit(String headingPath, String content, double score) {}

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
        if (!embeddingConfigured()) {
            throw new AgentException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Chưa cấu hình khóa API embedding, chưa nạp được kho tri thức.");
        }
        List<Chunk> chunks = MarkdownChunker.chunk(content == null ? "" : content);
        if (chunks.isEmpty()) throw new AgentException(HttpStatus.BAD_REQUEST, "File không có nội dung nào để nạp.");
        List<float[]> vectors = new ArrayList<>();
        for (int i = 0; i < chunks.size(); i += 50) {
            vectors.addAll(embedder.embed(chunks.subList(i, Math.min(chunks.size(), i + 50)).stream()
                    .map(c -> c.headingPath() + "\n" + c.content()).toList()));
        }
        String tenFile = cat(fileName, 200);
        UUID version = UUID.randomUUID();
        jdbc.update("INSERT INTO knowledge_version (id, file_name, uploaded_by, chunk_count, active) VALUES (?, ?, ?, ?, FALSE)",
                version, tenFile, uploadedBy, chunks.size());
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

    /** Cau hoi rong → rong. Chua co khoa embedding → 503 kem ly do (admin "Hoi thu" thay, tool bao lai). */
    public List<SearchHit> search(String q) {
        if (q == null || q.isBlank()) return List.of();
        if (!embeddingConfigured()) {
            throw new AgentException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Chưa cấu hình khóa API embedding, chưa tra được kho tri thức.");
        }
        float[] v;
        try {
            v = embedder.embed(List.of(q)).get(0);
        } catch (RuntimeException e) {
            log.warn("Embedding cau hoi loi: {}", e.toString());
            throw new AgentException(HttpStatus.SERVICE_UNAVAILABLE, "Chưa tìm được trong kho tri thức, thử lại sau.");
        }
        return jdbc.query("""
                SELECT heading_path, content, 1 - (embedding OPERATOR(public.<=>) ?::public.vector) AS score
                FROM knowledge_chunk ORDER BY embedding OPERATOR(public.<=>) ?::public.vector LIMIT ?""",
                (rs, i) -> new SearchHit(rs.getString(1), rs.getString(2), rs.getDouble(3)),
                literal(v), literal(v), props.knowledgeTopK())
                .stream().filter(h -> h.score() >= props.knowledgeMinScore()).toList();
    }

    public Map<String, Object> overview() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("current", jdbc.queryForList("SELECT id, file_name, uploaded_by, uploaded_at, chunk_count FROM knowledge_version WHERE active"));
        m.put("history", jdbc.queryForList("SELECT id, file_name, uploaded_by, uploaded_at, chunk_count, active FROM knowledge_version ORDER BY uploaded_at DESC LIMIT 20"));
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
}
