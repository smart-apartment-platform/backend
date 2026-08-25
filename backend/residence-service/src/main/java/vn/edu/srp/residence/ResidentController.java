package vn.edu.srp.residence;

import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import vn.edu.srp.residence.dto.CreateResidentRequest;
import vn.edu.srp.residence.dto.ResidentResponse;
import vn.edu.srp.residence.dto.UpdateResidentRequest;

import java.util.List;
import java.util.UUID;

/**
 * Danh ba cu dan.
 *
 * <p>Duong dan noi bo {@code /residents}; qua gateway thanh
 * {@code /api/v1/residence/residents} va rot vao luat da co san:
 * GET cho ADMIN/MANAGER/RESIDENT, con POST/PATCH/DELETE chi ADMIN/MANAGER.
 * Khong phai them luat moi o gateway.
 */
@RestController
@RequestMapping("/residents")
public class ResidentController {

    private final ResidentService residentService;

    ResidentController(ResidentService residentService) {
        this.residentService = residentService;
    }

    @GetMapping
    List<ResidentResponse> list() {
        return residentService.list();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    ResidentResponse create(@Valid @RequestBody CreateResidentRequest req) {
        return residentService.create(req);
    }

    @PatchMapping("/{id}")
    ResidentResponse update(@PathVariable UUID id, @Valid @RequestBody UpdateResidentRequest req) {
        return residentService.update(id, req);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(@PathVariable UUID id) {
        residentService.delete(id);
    }
}
