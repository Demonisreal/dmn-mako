package de.dmnsoftware.mako.edifact.internal.adapter;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(Edifactkonfiguration.class)
class EdifactConfig {}
