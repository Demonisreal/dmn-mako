package de.dmnsoftware.mako.transport.internal.adapter;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(Mandantenkonfiguration.class)
class TransportConfig {}
