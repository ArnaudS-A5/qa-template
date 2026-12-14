# Récupérer un secret

Dans le projet consommateur, renseigner dans `serenity.conf` les coordonnées du Central Credential Provider. Les propriétés JVM homonymes non vides ont priorité. Ne jamais renseigner le mot de passe dans ces propriétés.

```hocon
qa.cyberark {
  url = "https://coffre.example.org/AIMWebService/api/Accounts"
  appId = "automation"
  safe = "qa"
  folder = "Root"
}
```

Le nom logique correspond au champ Object. Le second appel choisit explicitement un autre coffre.

```java
SecretManager secrets = SecretManagers.get();
Secret principal = secrets.getSecret("compte-test");
Secret autre = secrets.getSecret("qa-batch", "compte-batch");
```

Transmettre directement le `Secret` à la surcharge `type(By, Secret)`. Ne jamais journaliser `value()`.

Le client utilise la configuration TLS de la JVM. Le serveur doit autoriser l’application et le poste d’exécution. Aucune redirection ni mise en cache des secrets. Les erreurs lèvent `SecretException` sans inclure la réponse. Seule l’adresse IPv4 locale littérale `127.0.0.1` accepte HTTP pour le test simulé de `qa-test` (`SecretManagerTest`, serveur JDK). La validation sur un véritable coffre reste à effectuer.
