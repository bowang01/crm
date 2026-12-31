package nz.co.fernwork.crm.delivery.checklist;

import java.util.Base64;
import nz.co.fernwork.crm.shared.web.CrmException;
import nz.co.fernwork.crm.shared.web.ErrorCode;

/**
 * The drawn signature the browser sends: base64 of a real PNG, at most 300 KB of picture. Only the signature of
 * the PNG file and the size are checked; the picture is kept as it came and is never decoded on the server.
 */
final class SignaturePng {

    static final int MAX_BYTES = 300 * 1024;
    private static final byte[] MAGIC = {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A};

    private SignaturePng() {}

    /** VALIDATION_FAILED unless it is base64 of a PNG of at most MAX_BYTES. */
    static byte[] decode(String base64) {
        byte[] bytes;
        try {
            bytes = Base64.getDecoder().decode(base64.strip());
        } catch (IllegalArgumentException e) {
            throw new CrmException(ErrorCode.VALIDATION_FAILED, "The signature is not a picture");
        }
        if (bytes.length > MAX_BYTES) {
            throw new CrmException(ErrorCode.VALIDATION_FAILED, "The signature is too big");
        }
        if (bytes.length <= MAGIC.length) {
            throw new CrmException(ErrorCode.VALIDATION_FAILED, "The signature is not a PNG picture");
        }
        for (int i = 0; i < MAGIC.length; i++) {
            if (bytes[i] != MAGIC[i]) {
                throw new CrmException(ErrorCode.VALIDATION_FAILED, "The signature is not a PNG picture");
            }
        }
        return bytes;
    }
}
