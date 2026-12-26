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

import static org.assertj.core.api.Assertions.assertThat;

import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.core.LoggerContext;
import org.apache.logging.log4j.core.config.AppenderRef;
import org.apache.logging.log4j.core.config.Configuration;
import org.apache.logging.log4j.core.config.ConfigurationFactory;
import org.apache.logging.log4j.core.config.ConfigurationSource;
import org.apache.logging.log4j.core.config.LoggerConfig;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class LoggingConfigurationTest {

    private final LoggerContext context = new LoggerContext("LoggingConfigurationTest");

    @AfterEach
    void closeContext() {
        context.close();
    }

    @ParameterizedTest
    @ValueSource(strings = {"log4j2.yaml", "log4j2-desktop.yaml"})
    void loggingConfiguration_noOverride_logsFromInfo(String resource) {
        var configuration = load(resource);

        assertThat(configuration.getRootLogger().getLevel()).isEqualTo(Level.INFO);
        assertThat(configuration.getLoggers().values())
                .extracting(LoggerConfig::getLevel)
                .containsOnly(Level.INFO);
    }

    @ParameterizedTest
    @ValueSource(strings = {"log4j2.yaml", "log4j2-desktop.yaml"})
    void loggingConfiguration_raisedLevel_isNotFilteredByAppenders(String resource) {
        var configuration = load(resource);

        assertThat(configuration.getLoggers().values())
                .flatExtracting(LoggerConfig::getAppenderRefs)
                .isNotEmpty()
                .extracting(AppenderRef::getLevel)
                .containsOnlyNulls();
    }

    private Configuration load(String resource) {
        var source = ConfigurationSource.fromResource(resource, getClass().getClassLoader());
        var configuration = ConfigurationFactory.getInstance().getConfiguration(context, source);
        context.start(configuration);
        return configuration;
    }
}
