/*
 *    Copyright (c) 2024-2026 SOPTIM AG
 *
 *    Licensed under the Apache License, Version 2.0 (the "License");
 *    you may not use this file except in compliance with the License.
 *    You may obtain a copy of the License at
 *
 *        http://www.apache.org/licenses/LICENSE-2.0
 *
 *    Unless required by applicable law or agreed to in writing, software
 *    distributed under the License is distributed on an "AS IS" BASIS,
 *    WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 *    See the License for the specific language governing permissions and
 *    limitations under the License.
 *
 */

package org.rdfarchitect.config;

import jakarta.servlet.http.HttpSessionListener;

import org.rdfarchitect.listeners.DatasetSessionListener;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.boot.web.servlet.ServletListenerRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration
public class WebConfig implements WebMvcConfigurer {

    private final FrontendConfig frontendConfig;

    public WebConfig(FrontendConfig frontendConfig) {
        this.frontendConfig = frontendConfig;
    }

    @Override
    public void addCorsMappings(CorsRegistry registry) {
        registry.addMapping(frontendConfig.getAccessRoute() + "/**")
                .allowedOrigins(frontendConfig.getUrl())
                .allowedMethods("GET", "POST", "PUT", "DELETE", "OPTIONS", "PATCH", "HEAD")
                .allowedHeaders("*")
                .allowCredentials(true)
                .maxAge(3600);
    }

    @Bean
    @ConditionalOnBooleanProperty(name = "database.enabled", matchIfMissing = true)
    public ServletListenerRegistrationBean<HttpSessionListener> sessionListener(
            DatasetSessionListener datasetSessionListener) {
        ServletListenerRegistrationBean<HttpSessionListener> listenerRegBean =
                new ServletListenerRegistrationBean<>();
        listenerRegBean.setListener(datasetSessionListener);
        return listenerRegBean;
    }
}
