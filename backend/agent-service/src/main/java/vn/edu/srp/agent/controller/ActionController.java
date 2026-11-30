package vn.edu.srp.agent.controller;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import vn.edu.srp.agent.dto.RequestUser;
import vn.edu.srp.agent.service.ActionService;

@RestController
public class ActionController {

    private final ActionService service;

    public ActionController(ActionService service) { this.service = service; }

    @PostMapping("/actions/{id}/confirm")
    ActionService.ActionResult confirm(@PathVariable String id, HttpServletRequest req) {
        return service.confirm(RequestUser.from(req), id);
    }

    @PostMapping("/actions/{id}/cancel")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void cancel(@PathVariable String id, HttpServletRequest req) {
        service.cancel(RequestUser.from(req), id);
    }
}
