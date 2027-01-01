#!/usr/bin/env bash
# Essai réel de l'alarme sur un téléphone simulé (image Android sans Google Play, qui accepte « adb root ») :
#   1. téléphone verrouillé par un code, écran éteint, application fermée, en veille prolongée (Doze),
#      comme posé sur une table toute la nuit : l'alarme s'ouvre en grand ;
#   2. téléphone redémarré, code pas encore saisi : l'alarme suivante sonne aussi ;
#   3. application mise à jour, puis téléphone passé à l'heure du Japon : le rappel suit le pays choisi ;
#   4. personne ne répond : l'alarme revient dix minutes après, puis s'arrête au bout d'une heure.
# ATTENTION : change l'heure et le code du téléphone. Ne jamais lancer sur un vrai téléphone.
#
# Usage : scripts/essai-alarme.sh [app-debug.apk]
set -euo pipefail

apk="${1:-app/build/outputs/apk/debug/app-debug.apk}"
app=io.github.khaliltabbal.tabbalia
images=app/build/essai-alarme
mkdir -p "$images"

if [[ "$(adb shell getprop ro.kernel.qemu)$(adb shell getprop ro.boot.qemu)" != *1* ]]; then
  echo "Refus : ceci n'est pas un téléphone simulé." >&2
  exit 1
fi

# Certaines commandes n'existent pas sur les anciens Android.
version=$(adb shell getprop ro.build.version.sdk | tr -d '\r')
depuis() { ((version >= $1)); }

dire() { printf '\n== %s\n' "$*"; }
photo() { adb exec-out screencap -p > "$images/$1.png"; }
echec() {
  echo "ÉCHEC : $*" >&2
  photo echec || true
  adb shell dumpsys window | grep -E 'mCurrentFocus|mFocusedApp' >&2 || true
  adb shell dumpsys alarm | grep -A12 "$app" | head -40 >&2 || true
  adb shell dumpsys audio | grep -E 'state:|usage=' | tail -15 >&2 || true
  adb logcat -d -t 300 '*:W' | tail -80 >&2
  exit 1
}

# attendre <secondes> <message d'échec> <commande…>
attendre() {
  local limite=$((SECONDS + $1)) message="$2"
  shift 2
  until "$@"; do
    ((SECONDS < limite)) || echec "$message"
    sleep 2
  done
}

demarre() { [[ "$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" == 1 ]]; }
# Juste après un démarrage, la liaison avec le téléphone peut encore se couper : la demande est alors refaite.
est_root() { adb root > /dev/null 2>&1; adb wait-for-device; [[ "$(adb shell id -u 2>/dev/null | tr -d '\r')" == 0 ]]; }
# base <requête> : lit les données de l'application
base() { adb shell "sqlite3 /data/user_de/0/$app/databases/tabbalia.db \"$1\"" | tr -d '\r'; }
vaut() { [[ "$(base "$2")" == "$1" ]]; }
# Heure de la prochaine alarme annoncée par Android, en millisecondes ; rien s'il n'y en a pas.
prochaine() { adb shell dumpsys alarm | sed -n '/Next alarm clock information/,/^ *$/p' | grep -oE 'time:[0-9]+' | head -1 | cut -d: -f2 || true; }
programmee() { [[ -n "$(prochaine)" ]]; }
# toucher <texte> : appuie sur l'élément affiché ; échoue s'il n'y est pas encore
toucher() {
  local bornes
  bornes=$(adb exec-out uiautomator dump /dev/tty | grep -oE "text=\"$1\"[^>]*bounds=\"[^\"]*" | head -1 | grep -oE '[0-9]+' | tail -4 | xargs || true)
  read -r gauche haut droite bas <<< "$bornes"
  [[ -n "${bas:-}" ]] || return 1
  adb shell input tap $(((gauche + droite) / 2)) $(((haut + bas) / 2))
}
# Au premier démarrage, l'écran d'accueil d'Android, trop lent, peut couvrir l'application d'un « ne répond pas ».
choisir_france() {
  local bloque
  bloque=$(adb shell dumpsys window | grep -oE 'mCurrentFocus=.*Application Not Responding: [a-z0-9.]+' | grep -oE '[a-z0-9.]+$' | head -1 || true)
  if [[ -n "$bloque" && "$bloque" != "$app" ]]; then adb shell am force-stop "$bloque"; fi
  adb shell am start -W -n "$app/.MainActivity" > /dev/null
  toucher France
}
passer_root() { attendre 60 "le téléphone simulé refuse « adb root »" est_root; }
# contient <motif> <texte> : pas de « commande | grep -q », peu fiable avec pipefail
contient() { grep -qE "$1" <<< "$2"; }
sonne() { contient 'isForeground=true' "$(adb shell dumpsys activity services "$app")"; }
silencieux() { ! sonne; }
alarme_visible() { contient 'ResumedActivity.*AlarmActivity' "$(adb shell dumpsys activity activities)"; }
joue() { contient 'state:started.*usage=(USAGE_ALARM|4) ' "$(adb shell dumpsys audio)"; }
verrouille() { contient 'KeyguardShowing=true|mDreamingLockscreen=true|mShowingLockscreen=true|isStatusBarKeyguard=true' "$(adb shell dumpsys window; adb shell dumpsys activity activities)"; }

en_veille() { [[ "$(adb shell dumpsys deviceidle get deep | tr -d '\r')" == IDLE ]]; }
# Débranché, et application classée parmi celles qu'on n'ouvre presque jamais.
endormir() {
  adb shell dumpsys battery unplug
  if depuis 28; then adb shell am set-standby-bucket "$app" rare; fi
  adb shell dumpsys deviceidle enable all
  adb shell dumpsys deviceidle force-idle
  en_veille || echec "le téléphone n'entre pas en veille prolongée"
}
regler_fuseau() {
  # 3 : « setTimeZone », avant que la commande « alarm » n'existe.
  if depuis 31; then adb shell cmd alarm set-timezone "$1"; else adb shell service call alarm 3 s16 "$1" > /dev/null; fi
  [[ "$(adb shell getprop persist.sys.timezone | tr -d '\r')" == "$1" ]] || echec "le fuseau $1 est refusé"
}
# regler_heure <heure de Paris>, quel que soit le fuseau du téléphone
regler_heure() {
  local voulue reelle
  voulue=$(TZ=Europe/Paris date -d "$1" +%s)
  # 2 : « setTime », avant que la commande « alarm » ne sache le faire.
  if depuis 31; then adb shell cmd alarm set-time "${voulue}000"; else adb shell service call alarm 2 i64 "${voulue}000"; fi > /dev/null
  reelle=$(adb shell date +%s | tr -d '\r')
  ((reelle >= voulue && reelle < voulue + 10)) || echec "l'heure n'est pas réglée"
}

dire "Installation"
adb wait-for-device
attendre 600 "le téléphone ne démarre pas" demarre
passer_root
# Sinon le réseau simulé remet le téléphone à l'heure de Londres.
adb shell settings put global auto_time 0
adb shell settings put global auto_time_zone 0
regler_fuseau Europe/Paris
# Deux heures avant l'alarme : à moins de trente minutes, Android refuse la veille prolongée.
regler_heure '2027-01-14 11:00:00'
adb install -r "$apk" > /dev/null
if depuis 33; then adb shell pm grant "$app" android.permission.POST_NOTIFICATIONS; fi
adb shell am start -W -n "$app/.MainActivity" > /dev/null
sleep 5
attendre 60 "« France » n'est pas à l'écran" choisir_france
attendre 10 "le pays n'est pas enregistré" vaut Europe/Paris "SELECT value FROM setting WHERE name='place'"
photo 1-accueil

dire "Application fermée, téléphone verrouillé, en veille prolongée"
adb shell locksettings set-pin 1234 > /dev/null
adb shell input keyevent HOME
adb shell am kill "$app"
adb shell input keyevent SLEEP
sleep 3
endormir
# Android sort lui-même de la veille un peu avant un réveil : l'état n'est donc plus vérifié ensuite.
regler_heure '2027-01-14 12:59:30'
attendre 90 "l'alarme de 13h n'a pas sonné" sonne
attendre 30 "l'alarme ne s'affiche pas sur l'écran verrouillé" alarme_visible
verrouille || echec "le téléphone n'était pas verrouillé"
attendre 20 "aucun son d'alarme" joue
sleep 3
photo 2-alarme-verrouillee

dire "Redémarrage, code pas encore saisi"
# Les vieux téléphones chiffrés en bloc ne lancent aucune application avant la saisie du code : essai sans code.
chiffrement=$(adb shell getprop ro.crypto.type | tr -d '\r')
if [[ "$chiffrement" != file ]]; then adb shell locksettings clear --old 1234; fi
adb reboot
sleep 10
adb wait-for-device
attendre 900 "le téléphone ne redémarre pas" demarre
passer_root
if [[ "$chiffrement" == file ]]; then
  [[ "$(adb shell getprop sys.user.0.ce_available | tr -d '\r')" != true ]] || echec "le téléphone est déjà déverrouillé"
fi
attendre 60 "aucune alarme n'est programmée après le redémarrage" programmee
# Le téléphone simulé reprend le fuseau de la machine à chaque démarrage.
regler_fuseau Europe/Paris
# Écran éteint : sur un téléphone déverrouillé et allumé, Android n'affiche qu'un bandeau.
adb shell input keyevent SLEEP
regler_heure '2027-01-14 15:59:30'
attendre 90 "l'alarme de 16h n'a pas sonné après le redémarrage" sonne
attendre 30 "l'alarme ne s'affiche pas avant la saisie du code" alarme_visible
sleep 3
photo 3-alarme-apres-redemarrage

dire "Mise à jour de l'application"
adb install -r "$apk" > /dev/null
attendre 30 "aucune alarme n'est programmée après la mise à jour" programmee

dire "Téléphone passé à l'heure du Japon"
regler_fuseau Asia/Tokyo
sleep 5
regler_heure '2027-01-14 18:59:30'
sept_heures_du_soir="at='2027-01-14T19:00'"
attendre 90 "l'alarme de 19h n'a pas sonné à l'heure du pays choisi" \
  vaut 1 "SELECT count(*) FROM alarm WHERE $sept_heures_du_soir AND rang - due < 60000"
attendre 20 "aucun son d'alarme à 19h" joue
photo 4-alarme-apres-changement-de-fuseau

dire "Personne ne répond"
regler_heure '2027-01-14 19:10:20'
attendre 60 "l'alarme ne revient pas dix minutes après" \
  vaut 1 "SELECT count(*) FROM dose NATURAL JOIN (SELECT at, due FROM alarm) WHERE $sept_heures_du_soir AND event='REMINDED' AND moment - due > 600000"
attendre 20 "aucun son à la relance" joue
regler_heure '2027-01-14 19:59:30'
attendre 60 "la prise n'est pas notée oubliée après une heure" vaut MISSED "SELECT event FROM dose WHERE $sept_heures_du_soir"
attendre 20 "l'alarme sonne encore après l'oubli" silencieux

! contient "$app" "$(adb logcat -d -b crash)" || echec "l'application s'est arrêtée toute seule"
dire "Tout est bon. Images : $images"
