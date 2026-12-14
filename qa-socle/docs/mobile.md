# Premiers gestes mobiles

Utiliser une session Appium Android ou iOS gérée par Serenity et un pilote qui prend en charge les actions tactiles W3C. Les sélecteurs restent des `By`. Les coordonnées sont celles du viewport natif.

```java
MobileSync mobile = new MobileSync();
mobile.scrollTo(By.id("confirmer"));
mobile.tap(By.id("confirmer"));
mobile.hideKeyboard();
```

- Les directions décrivent le mouvement du doigt. `scrollTo` cherche vers le bas de la page avec dix balayages vers le haut au maximum. Pour une liste imbriquée, privilégier `scroll(conteneur, direction)`. La portée `within` limite les recherches, pas la zone physique du balayage plein écran.
- Les gestes visent le centre des rectangles. Les composants partiellement masqués peuvent nécessiter un geste par coordonnées. Pour une WebView, attendre sa disponibilité avant de basculer puis employer les interactions web héritées. Revenir au contexte natif pour les gestes.
- `pressKey` accepte les noms des touches Android (ex. `BACK`) ou des boutons XCUITest (ex. `home`). Les touches, la rotation et les chemins de fichiers autorisés dépendent de la plateforme et des permissions.
- Pour lancer ou redémarrer, renseigner la capacité `appium:appPackage` (Android) ou `appium:bundleId` (iOS). `resetApp()` termine puis relance le processus en conservant les données. Un état vierge nécessite une stratégie de session propre à la plateforme.
- `pushFile` et `pullFile` manipulent des octets bruts. Le socle réalise l’encodage Base64 attendu par Appium à l’envoi.

La simulation couvre la structure des séquences et le routage de commandes. Les appareils Android et iOS, les permissions et la précision des gestes restent à valider sur un pilote mobile.
