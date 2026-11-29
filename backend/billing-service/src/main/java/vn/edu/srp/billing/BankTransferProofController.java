package vn.edu.srp.billing;

import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import java.util.UUID;

@RestController
@RequestMapping("/payments/bank-transfers/{paymentId}/proof")
class BankTransferProofController {
    private final BankTransferProofService service;
    BankTransferProofController(BankTransferProofService service) { this.service = service; }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void upload(@RequestHeader("X-User-Id") UUID userId, @PathVariable UUID paymentId,
                @RequestPart("file") MultipartFile file) { service.upload(userId, paymentId, file); }

    @GetMapping
    ResponseEntity<byte[]> read(@RequestHeader("X-User-Id") UUID userId, @RequestHeader("X-Roles") String roles,
                                @PathVariable UUID paymentId) {
        BankTransferProof proof = service.read(userId, roles, paymentId);
        return ResponseEntity.ok().contentType(MediaType.parseMediaType(proof.mimeType))
                .cacheControl(CacheControl.noStore()).header("X-Content-Type-Options", "nosniff")
                .body(proof.content);
    }
}
