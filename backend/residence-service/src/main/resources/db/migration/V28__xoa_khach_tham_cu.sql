-- Lat 4 (spec 2026-10-02 muc 9): khach tham chi con o he B (bang visitor). Theo quyet dinh 6
-- cua spec, bo du lieu khach tham cu trong resident_visitor, KHONG chuyen doi sang he B.
-- Bang nay tu nay chi giu phieu shipper.
--
-- Dieu kien "la giao hang" phai khop ResidentPortalService.isDeliveryPurpose: bo dau (NFD roi
-- xoa ky tu dau ket hop), viet thuong, chua "giao hang" | "shipper" | "giao nhan". Day dau ket
-- hop o day rong hon \p{M} can dung cho tieng Viet, nen dong nao Java coi la giao hang thi o
-- day cung giu lai. Dong purpose NULL khong co (cot NOT NULL tu V7).
DELETE FROM resident_visitor
WHERE NOT (
    lower(regexp_replace(normalize(purpose, NFD),
                         '[̀-ͯ᪰-᫿᷀-᷿⃐-⃿︠-︯]', '', 'g'))
        ~ '(giao hang|shipper|giao nhan)'
);
