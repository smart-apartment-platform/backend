package vn.edu.srp.residence.controller;

import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import vn.edu.srp.common.web.PageResponse;
import vn.edu.srp.residence.dto.CreateHouseholdRequest;
import vn.edu.srp.residence.dto.HouseholdResponse;
import vn.edu.srp.residence.dto.UpdateHouseholdRequest;

import java.util.UUID;
import vn.edu.srp.residence.service.HouseholdService;

@RestController
@RequestMapping("/households")
public class HouseholdController {

    private final HouseholdService householdService;

    HouseholdController(HouseholdService householdService) {
        this.householdService = householdService;
    }

    @GetMapping
    PageResponse<HouseholdResponse> list(@RequestHeader("X-Roles") String role,
                                  @RequestParam(required = false) Integer page,
                                  @RequestParam(required = false) Integer size) {
        return householdService.list(role, page, size);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    HouseholdResponse create(@Valid @RequestBody CreateHouseholdRequest req) {
        return householdService.create(req);
    }

    @PatchMapping("/{id}")
    HouseholdResponse update(@PathVariable UUID id, @Valid @RequestBody UpdateHouseholdRequest req) {
        return householdService.update(id, req);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(@PathVariable UUID id) {
        householdService.delete(id);
    }
}
