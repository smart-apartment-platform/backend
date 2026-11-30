"""Xuất mô hình lớp ra XMI 2.1 (UML 2.1) để Import vào Visual Paradigm.

Dùng chung dữ liệu với mo-hinh-lop-he-thong.py (thuộc tính đọc từ entity, quan hệ đã đối chiếu code).
Chạy:  python3 docs/so-do/mo-hinh-lop-xmi.py   ->  mo-hinh-lop-he-thong.xmi
"""
import importlib.util
from pathlib import Path
from xml.sax.saxutils import quoteattr

HERE = Path(__file__).resolve().parent
spec = importlib.util.spec_from_file_location("mh", HERE / "mo-hinh-lop-he-thong.py")
mh = importlib.util.module_from_spec(spec)
spec.loader.exec_module(mh)

out, types, ids = [], {}, {}


def q(s):
    return quoteattr(s)


def type_id(t):
    if t not in types:
        types[t] = f"T{len(types)}"
    return types[t]


def stereotype(name, folder):
    if folder is None:
        return "table"
    if name.endswith("Doc"):
        return "document"
    return "read model" if name in mh.READ_MODEL else "entity"


def mult(m):
    """'0..*' -> (lower, upper)."""
    lo, _, hi = m.partition("..")
    return lo, (hi or lo)


def end_xml(eid, owner_type, assoc, m, composite):
    lo, hi = mult(m)
    agg = ' aggregation="composite"' if composite else ""
    return (f'<ownedEnd xmi:type="uml:Property" xmi:id="{eid}" type="{owner_type}" association="{assoc}"{agg}>'
            f'<lowerValue xmi:type="uml:LiteralInteger" xmi:id="{eid}_l" value="{lo}"/>'
            f'<upperValue xmi:type="uml:LiteralUnlimitedNatural" xmi:id="{eid}_u" value="{hi}"/></ownedEnd>')


for gi, (title, _bg, classes) in enumerate(mh.GROUPS):
    out.append(f'<packagedElement xmi:type="uml:Package" xmi:id="P{gi}" name={q(title)}>')
    for name, folder in classes:
        cid = "C_" + name
        ids[name] = cid
        out.append(f'<packagedElement xmi:type="uml:Class" xmi:id="{cid}" name={q(name)}>')
        out.append(f'<ownedComment xmi:type="uml:Comment" xmi:id="{cid}_doc" body={q("«" + stereotype(name, folder) + "»")}/>')
        for k, f in enumerate(mh.fields(name, folder)):
            n, _, t = f.partition(" : ")
            out.append(f'<ownedAttribute xmi:type="uml:Property" xmi:id="{cid}_a{k}" name={q(n)} '
                       f'visibility="private" type="{type_id(t)}"/>')
        out.append("</packagedElement>")
    out.append("</packagedElement>")

rel = []
for i, (a, ma, b, mb, key, kind) in enumerate(mh.R):
    if kind == "sync":  # đồng bộ read model: phụ thuộc, không phải liên kết
        rel.append(f'<packagedElement xmi:type="uml:Dependency" xmi:id="D{i}" name={q(key)} '
                   f'client="{ids[b]}" supplier="{ids[a]}"/>')
        continue
    aid = f"A{i}"
    name = key if kind != "x" else f"{key} (xuyên dịch vụ)"
    # đầu kiểu B mang bội số của B; hợp thành đặt ở đầu phía phần (B) theo UML
    rel.append(f'<packagedElement xmi:type="uml:Association" xmi:id="{aid}" name={q(name)} '
               f'memberEnd="{aid}_a {aid}_b">'
               + end_xml(f"{aid}_a", ids[a], aid, ma, False)
               + end_xml(f"{aid}_b", ids[b], aid, mb, kind == "comp")
               + "</packagedElement>")

prims = "".join(f'<packagedElement xmi:type="uml:DataType" xmi:id="{tid}" name={q(t)}/>' for t, tid in types.items())
xmi = ('<?xml version="1.0" encoding="UTF-8"?>\n'
       '<xmi:XMI xmi:version="2.1" xmlns:xmi="http://schema.omg.org/spec/XMI/2.1" '
       'xmlns:uml="http://schema.omg.org/spec/UML/2.1">\n'
       '<uml:Model xmi:type="uml:Model" xmi:id="M" name="Smart Residence Platform">\n'
       + "\n".join(out) + "\n"
       + "\n".join(rel) + "\n"
       + '<packagedElement xmi:type="uml:Package" xmi:id="PTYPES" name="Kiểu dữ liệu">' + prims + "</packagedElement>\n"
       + "</uml:Model>\n</xmi:XMI>\n")
(HERE / "mo-hinh-lop-he-thong.xmi").write_text(xmi)
print(f"ok: {len(ids)} lớp, {len(rel)} quan hệ, {len(types)} kiểu")
