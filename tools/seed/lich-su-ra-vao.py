"""Bo sung du lieu mo phong van hanh ma API khong tao duoc (can camera + ai-service that):
- lich su quet mat 7 ngay cua cu dan (diem giong nhau that te), vai luot bao ve xac nhan,
- nguoi la / nghi anh gia bi tu choi + canh bao tuong ung,
- ho so cu dan: so dien thoai, ngay sinh, que quan, da xac minh CCCD va dang ky khuon mat.
Chi chay tren DB demo: python3 tools/seed/lich-su-ra-vao.py | docker exec -i srp-postgres psql -q -U srp_admin -d srp_demo
"""
import random, subprocess, uuid
from datetime import datetime, timedelta, timezone

random.seed(2026)
DB = "srp_demo"
def q(sql):
    out = subprocess.run(["docker", "exec", "srp-postgres", "psql", "-U", "srp_admin", "-d", DB, "-tAc", sql],
                         capture_output=True, text=True, check=True).stdout
    return [l.split("|") for l in out.strip().splitlines() if l]

cu_dan = q("select id, full_name, apartment_code from residence.resident where user_id is not null order by apartment_code")
bao_ve = [r[0] for r in q("select id from identity.app_user where username in ('hung.le','toan.pham','phuoc.nguyen','nam.vo')")]
VN = timezone(timedelta(hours=7))
now = datetime.now(VN)
s = lambda x: "NULL" if x is None else "'" + str(x).replace("'", "''") + "'"
out = ["BEGIN;"]

# --- Ho so cu dan ---
QUE = ["TP. Hồ Chí Minh", "Hà Nội", "Đồng Nai", "Nam Định", "Bình Định", "Cần Thơ", "Nghệ An", "Long An", "Huế", "Quảng Ngãi", "Thanh Hóa", "Bến Tre", "Đà Nẵng"]
for i, (rid, ten, can) in enumerate(cu_dan):
    phone = "09" + "".join(str(random.randint(0, 9)) for _ in range(8))
    xac_minh = i not in (5, 11)   # 2 cu dan moi chua xac minh CCCD
    out.append(f"update residence.resident set phone={s(phone)}, hometown={s(QUE[i % len(QUE)])}, nationality='Việt Nam', "
               f"verification_status={s('VERIFIED' if xac_minh else 'NOT_VERIFIED')}, "
               f"verified_at={'now() - interval ' + s(str(30 + i * 7) + ' days') if xac_minh else 'NULL'}, "
               f"face_enrolled_count={5 if xac_minh else 0}, face_enrolled_at={'now() - interval ' + s(str(29 + i * 7) + ' days') if xac_minh else 'NULL'}, "
               f"face_consent_at={'now() - interval ' + s(str(29 + i * 7) + ' days') if xac_minh else 'NULL'} where id={s(rid)};")

def ev(t, typ, ten, ma, can, dir_, dec, note, score, gate, op=None):
    out.append("insert into access.access_event(id,subject_type,subject_name,identifier,apartment_code,access_method,direction,decision,note,operator_id,occurred_at,gate,match_score) "
               f"values ({s(uuid.uuid4())},{s(typ)},{s(ten)},{s(ma)},{s(can)},'FACE_SCAN',{s(dir_)},{s(dec)},{s(note)},{s(op)},{s(t.isoformat())},{s(gate)},{score if score is not None else 'NULL'});")
    return out[-1].split("values ('")[1].split("'")[0]

# --- Cu dan ra vao 7 ngay ---
da_xac_minh = [c for i, c in enumerate(cu_dan) if i not in (5, 11)]
for d in range(6, -1, -1):
    ngay = (now - timedelta(days=d)).replace(hour=0, minute=0, second=0, microsecond=0)
    for rid, ten, can in da_xac_minh:
        for (h0, h1, dir_) in [(6.5, 9, "OUT"), (11, 13.5, "IN"), (13, 14, "OUT"), (17, 21.5, "IN")]:
            if random.random() < (0.35 if h0 in (11, 13) else 0.85):
                t = ngay + timedelta(hours=random.uniform(h0, h1))
                if t > now: continue
                gate = "HAM_XE" if random.random() < 0.35 else "CONG_CHINH"
                sc = round(random.uniform(0.40, 0.55), 4) if random.random() < 0.06 else round(random.uniform(0.58, 0.86), 4)
                if sc < 0.55:
                    ev(t, "RESIDENT", ten, rid, can, dir_, "ALLOWED", "bao ve xac nhan sau khi doi chieu", sc, gate, random.choice(bao_ve))
                else:
                    ev(t, "RESIDENT", ten, rid, can, dir_, "ALLOWED", None, sc, gate)

# --- Nguoi la va anh gia: luot tu choi + canh bao ---
LA = [(6, 22.3, "khong nhan ra khuon mat nay", "DA_XU_LY", "Người giao hàng đi nhầm cổng, đã hướng dẫn sang quầy lễ tân"),
      (5, 10.1, "khong nhan ra khuon mat nay", "DA_XU_LY", "Khách của căn A1-404 chưa đăng ký trước, đã gọi chủ nhà xác nhận"),
      (4, 23.6, "nghi ngo anh gia (liveness 0.3120)", "DA_XU_LY", "Đối tượng dùng ảnh in trên điện thoại, đã trích camera và báo công an phường"),
      (3, 15.4, "khong nhan ra khuon mat nay", "DA_XU_LY", "Thợ sửa ống nước, đã liên hệ căn A1-1001 xác nhận cho vào"),
      (2, 19.8, "khong nhan ra khuon mat nay", "DA_XU_LY", "Người tìm thuê căn hộ, đã mời lên văn phòng ban quản lý"),
      (1, 8.7, "khong nhan ra khuon mat nay", "DA_XU_LY", "Nhân viên vệ sinh mới, chưa có trong danh sách"),
      (0, max(0.5, now.hour - 1.2 + now.minute / 60), "khong nhan ra khuon mat nay", "MOI", None),
      (0, max(0.6, now.hour - 0.4 + now.minute / 60), "nghi ngo anh gia (liveness 0.2875)", "MOI", None)]
for d, h, ly_do, tt, ghi in LA:
    t = (now - timedelta(days=d)).replace(hour=0, minute=0, second=0, microsecond=0) + timedelta(hours=h)
    if t > now: t = now - timedelta(minutes=20)
    gate = "CONG_CHINH" if random.random() < 0.7 else "HAM_XE"
    sc = round(random.uniform(0.12, 0.36), 4)
    eid = ev(t, "UNKNOWN", "KHONG XAC DINH", "UNKNOWN", None, "IN", "DENIED", ly_do, sc, gate)
    gv = random.choice(bao_ve)
    xu_ly = tt != "MOI"
    out.append("insert into access.security_alert(id,loai,muc_do,dinh_danh,ten_doi_tuong,can_ho,cong,mo_ta,access_event_id,so_lan,lan_dau,lan_cuoi,trang_thai,nguoi_xu_ly,xu_ly_luc,ghi_chu) "
               f"values ({s(uuid.uuid4())},'NGUOI_LA','CAO','UNKNOWN','KHONG XAC DINH',NULL,{s(gate)},{s(ly_do)},{s(eid)},{random.choice([1,1,2,3])},"
               f"{s(t.isoformat())},{s((t + timedelta(seconds=40)).isoformat())},{s(tt)},{s(gv) if xu_ly else 'NULL'},"
               f"{s((t + timedelta(minutes=random.randint(2, 9))).isoformat()) if xu_ly else 'NULL'},{s(ghi)});")
out.append("COMMIT;")
print("\n".join(out))
