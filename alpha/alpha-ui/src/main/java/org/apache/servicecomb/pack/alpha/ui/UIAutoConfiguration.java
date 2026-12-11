/*
 * Licensed to the Apache Software Foundation (ASF) under one or more
 * contributor license agreements.  See the NOTICE file distributed with
 * this work for additional information regarding copyright ownership.
 * The ASF licenses this file to You under the Apache License, Version 2.0
 * (the "License"); you may not use this file except in compliance with
 * the License.  You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package org.apache.servicecomb.pack.alpha.ui;

import org.apache.servicecomb.pack.alpha.ui.config.WebSocketConfig;
import org.apache.servicecomb.pack.alpha.ui.controller.IndexController;
import org.apache.servicecomb.pack.alpha.ui.controller.TransactionController;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.servlet.LocaleResolver;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import org.springframework.web.servlet.i18n.CookieLocaleResolver;
import org.springframework.web.servlet.i18n.LocaleChangeInterceptor;

import java.util.Locale;

@Configuration
// the admin UI also works in saga-db mode, where the transactions are read back from the event table
@ConditionalOnExpression("'${alpha.feature.akka.enabled:false}'.equalsIgnoreCase('true') or '${alpha.spec.names:}'.contains('saga-db')")
@Import({WebSocketConfig.class, IndexController.class, TransactionController.class})
public class UIAutoConfiguration implements WebMvcConfigurer {

  @Bean
  public RestTemplate restTemplate(){
    return new RestTemplate();
  }

  // remember the language picked in the topbar across sessions, English by default
  @Bean
  public LocaleResolver localeResolver() {
    CookieLocaleResolver resolver = new CookieLocaleResolver("ALPHA_UI_LANG");
    resolver.setDefaultLocale(Locale.ENGLISH);
    return resolver;
  }

  // switch the locale with ?lang=en / ?lang=zh_CN on any UI page
  @Bean
  public LocaleChangeInterceptor localeChangeInterceptor() {
    LocaleChangeInterceptor interceptor = new LocaleChangeInterceptor();
    interceptor.setParamName("lang");
    return interceptor;
  }

  @Override
  public void addInterceptors(InterceptorRegistry registry) {
    registry.addInterceptor(localeChangeInterceptor());
  }
}
