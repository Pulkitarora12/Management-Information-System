package com.notes.notes.config.common;

import com.google.api.client.googleapis.javanet.GoogleNetHttpTransport;
import com.google.api.client.json.gson.GsonFactory;
import com.google.api.services.sheets.v4.Sheets;
import com.google.api.services.sheets.v4.SheetsScopes;
import com.google.auth.http.HttpCredentialsAdapter;
import com.google.auth.oauth2.GoogleCredentials;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.ClassPathResource;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.Collections;

@Configuration
public class GoogleSheetsConfig {

    @Value("${google.sheets.credentials.file}")
    private String credentialsFile;

    @Value("${google.sheets.credentials.json:}")
    private String credentialsJson;

    @Value("${google.sheets.application.name}")
    private String applicationName;

    @Bean
    public Sheets sheetsClient() throws GeneralSecurityException, IOException {
        // Prefer the JSON from the environment; fall back to the classpath file
        InputStream in = credentialsJson != null && !credentialsJson.isBlank()
                ? new ByteArrayInputStream(credentialsJson.getBytes(StandardCharsets.UTF_8))
                : new ClassPathResource(credentialsFile).getInputStream();
        GoogleCredentials credentials = GoogleCredentials.fromStream(in)
                .createScoped(Collections.singleton(SheetsScopes.SPREADSHEETS));

        // Build and return the Sheets service
        return new Sheets.Builder(
                GoogleNetHttpTransport.newTrustedTransport(),
                GsonFactory.getDefaultInstance(),
                new HttpCredentialsAdapter(credentials))
                .setApplicationName(applicationName)
                .build();
    }
}