#!/bin/bash
P=br.app.alertadechuva; S=$P/.VigiaService; mkdir -p saida
[ -f android/teste/v2.apk ] || { echo "sem apk assinado: so compilacao"; exit 0; }
aud(){ echo "tocando: $(adb shell dumpsys audio | grep -iE 'usage=USAGE_ALARM' | grep -c state:started)"; }
foto(){ adb exec-out screencap -p > saida/$1.png; }
xy(){ adb shell uiautomator dump /sdcard/u.xml >/dev/null; adb pull /sdcard/u.xml saida/ui.xml >/dev/null; python3 - "$1" <<'Y'
import re,sys
s=open('saida/ui.xml').read();m=re.search(r'text="[^"]*'+sys.argv[1]+r'[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]',s,re.I)
if m: a=list(map(int,m.groups()));print((a[0]+a[2])//2,(a[1]+a[3])//2)
Y
}
toca(){ local c=$(xy "$1"); echo "toque '$1' em $c"; [ -n "$c" ] && adb shell input tap $c; sleep 2; }
fecha(){ adb shell input keyevent HOME; T=$(adb shell dumpsys activity recents | grep -oE "Task\{[^ ]+ #[0-9]+ [^}]*$P" | grep -oE "#[0-9]+" | head -1 | tr -d '#'); [ -n "$T" ] && adb shell am stack remove $T; }
logs(){ adb shell dumpsys activity exit-info $P 2>/dev/null | grep -E "timestamp|reason=|description" | head -12; adb logcat -d -b system,events | grep -iE "killing|am_kill|am_anr|lowmem|am_crash" | grep $P | tail -5; adb logcat -d -s AlertaChuva AndroidRuntime:E; adb logcat -c; }
adb root; sleep 4; adb wait-for-device; adb emu geo fix -46.79575 -22.87914
echo "== S: ajustes ficam salvos"
adb install -g android/app/build/outputs/apk/debug/app-debug.apk; adb shell dumpsys deviceidle whitelist +$P; adb logcat -c; adb shell am start -W -n $P/.MainActivity >/dev/null; sleep 35
ler(){ adb shell uiautomator dump /sdcard/u.xml >/dev/null; adb pull /sdcard/u.xml saida/ui.xml >/dev/null; python3 -c "
import re;s=open('saida/ui.xml').read();print([x for x in re.findall(r'text=\"([^\"]+)',s) if re.search(r'Volume:|sirene:|até:|fraca:|forte:|Raios:|INMET:|às:|horário:|Avisa com',x)], 'chaves', re.findall(r'checkable=\"true\" checked=\"(\w+)',s))"; }
desliza(){ adb shell uiautomator dump /sdcard/u.xml >/dev/null; adb pull /sdcard/u.xml saida/ui.xml >/dev/null; c=$(python3 -c "
import re;s=open('saida/ui.xml').read();a=list(map(int,re.search(r'content-desc=\"$1\"[^>]*bounds=\"\[(\d+),(\d+)\]\[(\d+),(\d+)\]',s).groups()));print(int(a[0]+(a[2]-a[0])*$2),(a[1]+a[3])//2)"); echo "barra $1 em $c"; adb shell input tap $c; sleep 1; }
sobe(){ adb shell input swipe 160 480 160 130 600; sleep 2; }
abre(){ adb shell am start -W -n $P/.MainActivity >/dev/null; sleep 6; toca Ajustes; sleep 2; }
abre; desliza Volume 0.25; toca "Repetir a sirene"; toca "3 vezes"; toca Vibrar; ler; foto s1
sobe; desliza "Chuva a até" 0.6; sobe; toca "Chuva fraca:"; toca "Só notificação"; toca "Raios:"; toca "Desligado"; ler; sobe; sobe; toca "Para de tocar"; toca "OK"; toca "Nesse horário"; toca "Nada toca"; ler; foto s2; toca Salvar; sleep 1; foto s3
adb shell am start-foreground-service -n $S -a teste >/dev/null; sleep 5; adb shell am start-foreground-service -n $S -a parar >/dev/null; sleep 2
adb shell "cat /data/data/$P/shared_prefs/vigia.xml" | grep -E '"(volume|vezes|vibrar|km|m_|noite)' | sort > saida/antes.txt; cat saida/antes.txt
echo "-- processo morto, sirene tocada, celular reiniciado"; adb shell am force-stop $P; adb reboot; adb wait-for-device; sleep 60; adb root; sleep 5; adb wait-for-device; adb shell input keyevent 82; sleep 10
abre; ler; sobe; sobe; ler; sobe; sobe; ler
adb shell "cat /data/data/$P/shared_prefs/vigia.xml" | grep -E '"(volume|vezes|vibrar|km|m_|noite)' | sort | diff - saida/antes.txt && echo "AJUSTES IGUAIS"
adb install -r -g android/app/build/outputs/apk/debug/app-debug.apk; sleep 5; adb shell "cat /data/data/$P/shared_prefs/vigia.xml" | grep -E '"(volume|vezes|vibrar|km|m_|noite)' | sort | diff - saida/antes.txt && echo "IGUAIS DEPOIS DE ATUALIZAR"
logs; adb uninstall $P
[ -f android/teste/completo ] || exit 0
echo "== A: sons com o app fechado (debug)"
adb install -g android/app/build/outputs/apk/debug/app-debug.apk; adb shell dumpsys deviceidle whitelist +$P; adb shell appops set $P REQUEST_INSTALL_PACKAGES deny
adb logcat -c; adb shell am start -W -n $P/.MainActivity >/dev/null; sleep 40; foto 1-aberto
toca Ajustes; sleep 2; foto 2-ajustes; adb shell input swipe 160 560 160 80 300; sleep 2; foto 2b-ajustes; adb shell input swipe 160 560 160 60 300; sleep 2; foto 2c-ajustes; adb shell input keyevent BACK; sleep 8
adb shell cmd media_session volume --stream 4 --get 2>/dev/null | tail -1
for n in "Chuva forte" "Chuva fraca" Raios; do adb shell am start -n $P/.MainActivity >/dev/null; sleep 2; toca "Testar alerta"; [ "$n" = "Chuva forte" ] && foto 3-testar; toca "$n"; fecha; adb shell input keyevent SLEEP; sleep 14; aud; sleep 40; adb shell input keyevent WAKEUP; sleep 1; done
logs
echo "== A1: mapa segue a localizacao sozinho"; adb shell am start -n $P/.MainActivity >/dev/null; sleep 3; adb emu geo fix -47.0608 -22.9056; sleep 25; foto 5-campinas; logs
adb emu geo fix -46.79575 -22.87914; sleep 15; foto 6-morungaba; adb shell input keyevent HOME
echo "== A1b: app fechado, celular mudou de cidade"; fecha; adb emu geo fix -47.0608 -22.9056; adb shell input keyevent SLEEP; sleep 420; adb shell input keyevent WAKEUP; logs | grep -E "local|acao|fim da"; adb emu geo fix -46.79575 -22.87914
echo "== A2: volumes e opcoes"
aj(){ adb shell am start-foreground-service -n $S -a checar --es ajuste "$1" >/dev/null; sleep 12; }
vol(){ adb shell dumpsys audio | grep -A8 "STREAM_ALARM" | grep -m1 -oE "streamVolume:[0-9]+"; }
echo "antes $(vol)"
for x in volume=10 volume=70,vezes=2 volume=0 m_forte=1 m_forte=0; do aj $x; echo "-- $x"; adb shell am start-foreground-service -n $S -a teste >/dev/null; sleep 4; aud; vol; adb shell am start-foreground-service -n $S -a parar >/dev/null; sleep 2; echo "depois $(vol)"; done
aj m_forte=3,volume=40,vezes=1; echo "-- botao de volume durante o som"; adb shell am start-foreground-service -n $S -a teste >/dev/null; sleep 3; adb shell cmd media_session volume --stream 4 --set 1; sleep 1; adb shell am start-foreground-service -n $S -a parar >/dev/null; sleep 2; adb shell "cat /data/data/$P/shared_prefs/vigia.xml" | grep volume; aj volume=40; logs
echo "== B: raios de verdade"; LL=$(python3 android/teste/onde_raio.py); echo "local: $LL"; set -- $LL
adb shell am start-foreground-service -n $S -a checar --es lat "' $1'" --es lon "' $2'" >/dev/null; sleep 45; aud; adb shell am start-foreground-service -n $S -a parar >/dev/null; sleep 3; logs
echo "== C: radar com chuva"; LL=$(python3 android/teste/onde_chove.py 2>/dev/null); echo "local: $LL"; set -- $LL
adb shell am start-foreground-service -n $S -a checar --es lat "' $1'" --es lon "' $2'" >/dev/null; sleep 40; aud; logs
echo "== C2: chuva fraca de dia e de noite"; LL=$(python3 android/teste/onde_chove.py fraca 2>/dev/null); echo "local: $LL"; set -- $LL
for tz in dia noite; do H=$(date -u +%-H); [ $tz = dia ] && alvo=14 || alvo=2; o=$(( (alvo-H+36)%24-12 )); [ $o -ge 0 ] && Z=Etc/GMT-$o || Z=Etc/GMT+$((-o)); adb shell service call alarm 3 s16 $Z >/dev/null; adb shell setprop persist.sys.timezone $Z; adb shell am start-foreground-service -n $S -a checar --es lat "' $1'" --es lon "' $2'" >/dev/null; sleep 25; echo "$tz $(adb shell date)"; logs; done
echo "== C3: noite com nada toca, chuva forte"; LL=$(python3 android/teste/onde_chove.py 2>/dev/null); set -- $LL; adb shell am start-foreground-service -n $S -a checar --es ajuste noiteTudo=true --es lat "' $1'" --es lon "' $2'" >/dev/null; sleep 25; aud; logs; adb uninstall $P
echo "== D: atualiza sozinho, sem toque (versao 2 -> site)"
adb install -g -i $P android/teste/v2.apk; adb shell appops set $P REQUEST_INSTALL_PACKAGES allow; adb shell dumpsys deviceidle whitelist +$P
adb shell am start -W -n $P/.MainActivity >/dev/null; sleep 60; adb shell dumpsys package $P | grep -m1 versionCode; echo "servico: pid $(adb shell pidof $P)"; logs; adb uninstall $P
echo "== E: atualizacao com confirmacao (instalado pelo navegador)"
adb install -g android/teste/v2.apk; adb shell appops set $P REQUEST_INSTALL_PACKAGES allow; adb shell dumpsys deviceidle whitelist +$P
adb shell am start -W -n $P/.MainActivity >/dev/null; sleep 40; foto 4-atualizar; toca '"?Update' ; sleep 15; adb shell dumpsys package $P | grep -m1 versionCode; logs
