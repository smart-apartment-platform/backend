package vn.edu.srp.agent.web;

import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
public class AgentExceptionHandler {

    @ExceptionHandler(AgentException.class)
    ProblemDetail agent(AgentException e) {
        return ProblemDetail.forStatusAndDetail(e.status(), e.getMessage());
    }
}
