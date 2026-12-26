package io.github.seenings.sys.config;

import java.util.Set;

import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import io.github.seenings.sys.constant.PublicConstant;
import io.github.seenings.sys.interceptor.TokenInterceptor;

/**
 * 网络控制的配置
 */
@AutoConfiguration
public class SeenWebMvcConfig implements WebMvcConfigurer {

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        // 仅 REST、SSE 接口需要令牌校验；图片与语音统一走 REST 资源接口，不再开放本地路径静态映射
        var pathPatterns = Set
                .of(PublicConstant.REST, PublicConstant.SSE_VERSION)
                .stream().map(n -> n + "**").toArray(String[]::new);
        registry.addInterceptor(new TokenInterceptor())
                .addPathPatterns(pathPatterns);
        WebMvcConfigurer.super.addInterceptors(registry);
    }
}
