package nz.co.fernwork.crm.invoicing.invoice;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import nz.co.fernwork.crm.shared.web.CrmException;
import nz.co.fernwork.crm.shared.web.ErrorCode;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Refuses a body of more than 1 MB sent to the Xero webhook before it is read (docs/adr/0015). A request that
 * declares no length is refused too, because its size is not known before it is read.
 */
@Configuration(proxyBeanMethods = false)
class XeroWebhookWebConfiguration implements WebMvcConfigurer {

    static final long MAX_BODY_BYTES = 1024 * 1024;

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new HandlerInterceptor() {
                    @Override
                    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
                        long length = request.getContentLengthLong();
                        if ("POST".equals(request.getMethod()) && (length < 0 || length > MAX_BODY_BYTES)) {
                            throw new CrmException(ErrorCode.VALIDATION_FAILED, "The request is too big");
                        }
                        return true;
                    }
                })
                .addPathPatterns(XeroWebhookController.PATH);
    }
}
