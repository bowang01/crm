package nz.co.fernwork.crm.messaging.signature;

import java.io.InputStream;
import java.time.Clock;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import nz.co.fernwork.crm.activities.spi.StoredFileService;
import nz.co.fernwork.crm.activities.spi.StoredFileService.CheckedFile;
import nz.co.fernwork.crm.messaging.signature.dto.SignatureResponse;
import nz.co.fernwork.crm.messaging.signature.dto.SignatureResponse.SignatureImageResponse;
import nz.co.fernwork.crm.shared.mail.EmailHtml;
import nz.co.fernwork.crm.shared.security.CurrentMember;
import nz.co.fernwork.crm.shared.security.CurrentUser;
import nz.co.fernwork.crm.shared.web.CrmException;
import nz.co.fernwork.crm.shared.web.ErrorCode;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

/**
 * The signed-in member's email signature and its pictures (docs/adr/0018). Every call works on the member's own
 * signature only; nobody else can read or change it.
 */
@Service
public class SignatureService {

    private final EmailSignatureRepository signatureRepository;
    private final SignatureImageRepository imageRepository;
    private final StoredFileService storedFileService;
    private final CurrentUser currentUser;
    private final Clock clock;

    SignatureService(
            EmailSignatureRepository signatureRepository,
            SignatureImageRepository imageRepository,
            StoredFileService storedFileService,
            CurrentUser currentUser,
            Clock clock) {
        this.signatureRepository = signatureRepository;
        this.imageRepository = imageRepository;
        this.storedFileService = storedFileService;
        this.currentUser = currentUser;
        this.clock = clock;
    }

    /** A picture's content, read by the editor and by the browser showing the signature. */
    public record ImageContent(String contentType, long sizeBytes, InputStream stream) {}

    /** Email HTML with cid: pictures, and those pictures. */
    public record SignatureForEmail(String html, List<InlinePicture> pictures) {}

    /** A picture sent as an inline part. */
    public record InlinePicture(String contentId, String contentType, byte[] content) {}

    @Transactional(readOnly = true)
    public SignatureResponse mine() {
        UUID userId = currentUser.requireMember().userId();
        return new SignatureResponse(
                signatureRepository.findByUser(userId).map(EmailSignature::getBodyHtml),
                imageRepository.findByUser(userId).stream()
                        .map(SignatureService::response)
                        .toList());
    }

    @Transactional
    public SignatureResponse save(String html) {
        UUID userId = currentUser.requireMember().userId();
        Set<UUID> ownImages = new HashSet<>(imageIds(imageRepository.findByUser(userId)));
        Optional<EmailSignature> current = signatureRepository.findByUser(userId);
        if (current.isPresent()) {
            current.get().change(html, ownImages);
        } else {
            signatureRepository.save(EmailSignature.write(userId, html, ownImages));
        }
        signatureRepository.flush();
        return mine();
    }

    /** Removes the signature; its pictures stay for a new one. Nothing happens when there is none. */
    @Transactional
    public void remove() {
        UUID userId = currentUser.requireMember().userId();
        signatureRepository.findByUser(userId).ifPresent(signature -> signature.remove(clock.instant()));
    }

    @Transactional
    public SignatureImageResponse addImage(MultipartFile upload) {
        CurrentMember member = currentUser.requireMember();
        CheckedFile file = storedFileService.check(upload);
        SignatureImage.check(
                file.contentType(),
                file.content().length,
                imageRepository.findByUser(member.userId()).size());
        String key = storedFileService.storeInTransaction(member.tenantId(), file.content());
        SignatureImage image = imageRepository.save(
                SignatureImage.of(member.userId(), file.contentType(), file.content().length, key));
        imageRepository.flush();
        return response(image);
    }

    @Transactional(readOnly = true)
    public ImageContent image(UUID id) {
        UUID userId = currentUser.requireMember().userId();
        SignatureImage image =
                imageRepository.findOfUser(id, userId).orElseThrow(() -> new CrmException(ErrorCode.NOT_FOUND));
        return new ImageContent(
                image.getContentType(), image.getSizeBytes(), storedFileService.open(image.getStorageKey()));
    }

    /** Removes the picture and takes it out of the signature. */
    @Transactional
    public void removeImage(UUID id) {
        UUID userId = currentUser.requireMember().userId();
        SignatureImage image =
                imageRepository.findOfUser(id, userId).orElseThrow(() -> new CrmException(ErrorCode.NOT_FOUND));
        image.remove(clock.instant());
        storedFileService.deleteAfterCommit(image.getStorageKey());
        Set<UUID> left = new HashSet<>(imageIds(imageRepository.findByUser(userId)));
        left.remove(id);
        signatureRepository.findByUser(userId).ifPresent(signature -> {
            String kept = EmailHtml.keepSignatureImages(signature.getBodyHtml(), left);
            if (EmailHtml.isBlank(kept)) {
                signature.remove(clock.instant());
            } else {
                signature.change(kept, left);
            }
        });
    }

    /**
     * The email HTML ready to send: the sender's own signature pictures become cid: references with their content
     * as inline parts; any other picture is removed (docs/adr/0018).
     */
    @Transactional(propagation = Propagation.MANDATORY, readOnly = true)
    public SignatureForEmail inlinePictures(UUID userId, String html) {
        List<UUID> ids = EmailHtml.signatureImageIds(html);
        List<SignatureImage> used = ids.isEmpty() ? List.of() : imageRepository.findOfUser(userId, ids);
        Map<UUID, String> contentIds = new LinkedHashMap<>();
        used.forEach(image -> contentIds.put(image.getId(), "signature-" + image.getId()));
        List<InlinePicture> pictures = used.stream()
                .map(image -> new InlinePicture(
                        contentIds.get(image.getId()),
                        image.getContentType(),
                        storedFileService.read(image.getStorageKey())))
                .toList();
        return new SignatureForEmail(EmailHtml.withInlineImages(html, contentIds), pictures);
    }

    private static List<UUID> imageIds(List<SignatureImage> images) {
        return images.stream().map(SignatureImage::getId).toList();
    }

    private static SignatureImageResponse response(SignatureImage image) {
        return new SignatureImageResponse(
                image.getId(), EmailHtml.SIGNATURE_IMAGE_PATH + image.getId(), image.getSizeBytes());
    }
}
