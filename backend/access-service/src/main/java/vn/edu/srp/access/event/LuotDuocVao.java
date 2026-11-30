package vn.edu.srp.access.event;

import vn.edu.srp.access.service.DoorService;

/**
 * Mot dong access_event ALLOWED vua duoc ghi tu quet mat. DoorService nghe sau commit va mo
 * cua ghep voi loi di (gate, direction). Chi phat khi DA GHI dong moi — 20 khung hinh cua
 * cung mot luot di qua la mot lenh mo, khong phai 20.
 */
public record LuotDuocVao(String gate, String direction) { }
