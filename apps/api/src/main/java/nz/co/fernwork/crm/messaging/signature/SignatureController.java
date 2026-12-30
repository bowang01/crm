package nz.co.fernwork.crm.messaging.signature;

import jakarta.validation.Valid;
import java.util.UUID;
import nz.co.fernwork.crm.messaging.signature.SignatureService.ImageContent;
import nz.co.fernwork.crm.messaging.signature.dto.SaveSignatureRequest;
import nz.co.fernwork.crm.messaging.signature.dto.SignatureResponse;
import nz.co.fernwork.crm.messaging.signature.dto.SignatureResponse.SignatureImageResponse;
import org.springframework.core.io.InputStreamResource;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/** The signed-in member's email signature in the current business (docs/adr/0018). */
@RestController
@RequestMapping("/api/v1/me/signature")
class SignatureController {

    private final SignatureService signatureService;

    SignatureController(SignatureService signatureService) {
        this.signatureService = signatureService;
    }

    @GetMapping
    SignatureResponse getMySignature() {
        return signatureService.mine();
    }

    /** Saves the signature; the HTML is cleaned and may show only the member's own pictures. */
    @PutMapping
    SignatureResponse saveMySignature(@Valid @RequestBody SaveSignatureRequest request) {
        return signatureService.save(request.bodyHtml());
    }

    @DeleteMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void removeMySignature() {
        signatureService.remove();
    }

    /** Adds a picture (PNG or JPG, at most 100 KB, at most two) as the part "file". */
    @PostMapping(path = "/images", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    SignatureImageResponse addSignatureImage(@RequestPart("file") MultipartFile file) {
        return signatureService.addImage(file);
    }

    /** The picture, shown in the editor; only its owner can open it. */
    @GetMapping("/images/{id}")
    ResponseEntity<InputStreamResource> showSignatureImage(@PathVariable UUID id) {
        ImageContent image = signatureService.image(id);
        return ResponseEntity.ok()
                .header("X-Content-Type-Options", "nosniff")
                .header("Content-Security-Policy", "default-src 'none'; sandbox")
                .cacheControl(CacheControl.noCache().cachePrivate())
                .contentType(MediaType.parseMediaType(image.contentType()))
                .contentLength(image.sizeBytes())
                .body(new InputStreamResource(image.stream()));
    }

    /** Removes the picture and takes it out of the signature. */
    @DeleteMapping("/images/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void removeSignatureImage(@PathVariable UUID id) {
        signatureService.removeImage(id);
    }
}
