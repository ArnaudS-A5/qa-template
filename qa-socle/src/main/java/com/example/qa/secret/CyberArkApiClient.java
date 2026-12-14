package com.example.qa.secret;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;

import net.serenitybdd.model.environment.EnvironmentSpecificConfiguration;
import net.thucydides.model.environment.SystemEnvironmentVariables;
import org.openqa.selenium.json.Json;

/** Client Central Credential Provider. Aucun cache de réponse et aucune redirection. */
final class CyberArkApiClient implements SecretManager {
    private static final HttpClient CLIENT = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5)).build();

    @Override
    public Secret getSecret(String name) {
        return getSecret(setting("safe"), name);
    }

    @Override
    public Secret getSecret(String safe, String object) {
        String query = "?AppID=" + encode(setting("appId")) + "&Safe=" + encode(safe)
                + "&Folder=" + encode(setting("folder")) + "&Object=" + encode(object);
        HttpRequest request = request(setting("url"), query);
        try {
            var response = CLIENT.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (response.statusCode() != 200) {
                throw new SecretException("Retrait du secret refusé (HTTP " + response.statusCode() + ").");
            }
            return extract(response.body());
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new SecretException("Retrait du secret interrompu.");
        } catch (IOException failure) {
            throw new SecretException("Communication impossible avec le coffre de secrets.");
        }
    }

    static Secret extract(String body) {
        // Les erreurs du parseur peuvent reproduire le corps reçu. Ne pas chaîner leur cause.
        try {
            Map<?, ?> fields = new Json().toType(body, Map.class);
            Object value = fields.get("Content");
            if (value instanceof String text && !text.isEmpty()) {
                return Secret.of(text);
            }
        } catch (RuntimeException invalidResponse) {
            throw new SecretException("Réponse du coffre illisible.");
        }
        throw new SecretException("Secret absent de la réponse du coffre.");
    }

    private static HttpRequest request(String url, String query) {
        try {
            URI uri = URI.create(url);
            // Seul le serveur de simulation local peut utiliser HTTP.
            boolean local = "http".equals(uri.getScheme()) && "127.0.0.1".equals(uri.getHost());
            if (uri.getHost() != null && (local || "https".equals(uri.getScheme()))
                    && uri.getUserInfo() == null && uri.getQuery() == null && uri.getFragment() == null) {
                return HttpRequest.newBuilder(URI.create(url + query)).timeout(Duration.ofSeconds(15))
                        .header("Accept", "application/json").GET().build();
            }
        } catch (IllegalArgumentException invalidUri) {
            throw new SecretException("URL du coffre invalide.");
        }
        throw new SecretException("Vérifiez qa.cyberark.url (URL HTTPS sans paramètres).");
    }

    private static String encode(String value) {
        if (value == null || value.isBlank()) {
            throw new SecretException("Identifiant de secret manquant.");
        }
        return URLEncoder.encode(value, StandardCharsets.UTF_8).replace("+", "%20");
    }

    private static String setting(String name) {
        String key = "qa.cyberark." + name;
        try {
            String override = System.getProperty(key);
            if (override != null && !override.isBlank()) {
                return override;
            }
            var env = SystemEnvironmentVariables.createEnvironmentVariables();
            var value = EnvironmentSpecificConfiguration.from(env).getOptionalProperty(key);
            if (value.isPresent() && !value.get().isBlank()) {
                return value.get();
            }
        } catch (RuntimeException invalidConfig) {
            throw new SecretException("Configuration illisible pour " + key);
        }
        throw new SecretException("Configuration manquante pour " + key);
    }
}
