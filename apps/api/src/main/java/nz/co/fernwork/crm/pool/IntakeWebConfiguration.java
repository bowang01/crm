package nz.co.fernwork.crm.pool;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import nz.co.fernwork.crm.shared.web.CrmException;
import nz.co.fernwork.crm.shared.web.ErrorCode;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Refuses a body of more than 20 KB sent to the public intake or by a Google Ads lead form before it is read
 * (docs/adr/0006-pool-intake.md, 0013). Meta may put many leads in one delivery, so its webhook gets 1 MB. A request
 * that declares no length is refused too, because its size is not known before it is read.
 */
@Configuration(proxyBeanMethods = false)
class IntakeWebConfiguration implements WebMvcConfigurer {

    static final long MAX_BODY_BYTES = 20 * 1024;
    static final long MAX_META_BODY_BYTES = 1024 * 1024;

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(limit(MAX_BODY_BYTES))
                .addPathPatterns("/api/v1/public/enquiries/*", "/api/v1/public/google-leads");
        registry.addInterceptor(limit(MAX_META_BODY_BYTES)).addPathPatterns("/api/v1/public/meta/webhook");
    }

    private static HandlerInterceptor limit(long maxBytes) {
        return new HandlerInterceptor() {
            @Override
            public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
                // A body without a declared length (chunked) could be any size: browsers always declare it
                long length = request.getContentLengthLong();
                if ("POST".equals(request.getMethod()) && (length < 0 || length > maxBytes)) {
                    throw new CrmException(ErrorCode.VALIDATION_FAILED, "The request is too big");
                }
                return true;
            }
        };
    }
}
