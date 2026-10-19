-- Moi cong toi da MOT camera quet mat (yeu cau 2026-10-19). Cong dang co nhieu camera thi giu
-- camera tao som nhat (tao_luc, roi id), xoa phan con lai.
DELETE FROM gate_camera c
USING (
    SELECT id, ROW_NUMBER() OVER (PARTITION BY gate_id ORDER BY tao_luc, id) AS thu_tu
    FROM gate_camera
) x
WHERE c.id = x.id AND x.thu_tu > 1;

DROP INDEX IF EXISTS idx_gate_camera_gate;
CREATE UNIQUE INDEX ux_gate_camera_gate ON gate_camera (gate_id);
