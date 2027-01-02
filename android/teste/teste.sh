#!/bin/bash
P=br.app.alertadechuva; S=$P/.VigiaService; mkdir -p saida
[ -f android/teste/v2.apk ] || { echo "sem apk assinado: so compilacao"; exit 0; }
aud(){ echo "tocando: $(adb shell dumpsys audio | grep -iE 'usage=USAGE_ALARM' | grep -c state:started)"; }
foto(){ adb exec-out screencap -p > saida/$1.png; }
xy(){ adb shell uiautomator dump /sdcard/u.xml >/dev/null; adb pull /sdcard/u.xml saida/ui.xml >/dev/null; python3 - "$1" <<'Y'
import re,sys
s=open('saida/ui.xml').read();m=re.search(r'text="'+('' if sys.argv[1][0]=='^' else '[^"]*')+sys.argv[1].lstrip('^')+r'[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]',s,re.I)
if m: a=list(map(int,m.groups()));print((a[0]+a[2])//2,(a[1]+a[3])//2)
Y
}
toca(){ local c=$(xy "$1"); echo "toque '$1' em $c"; [ -n "$c" ] && adb shell input tap $c; sleep 2; }
fecha(){ adb shell input keyevent HOME; T=$(adb shell dumpsys activity recents | grep -oE "Task\{[^ ]+ #[0-9]+ [^}]*$P" | grep -oE "#[0-9]+" | head -1 | tr -d '#'); [ -n "$T" ] && adb shell am stack remove $T; }
logs(){ adb shell dumpsys activity exit-info $P 2>/dev/null | grep -E "timestamp|reason=|description" | head -12; adb logcat -d -b system,events | grep -iE "killing|am_kill|am_anr|lowmem|am_crash" | grep $P | tail -5; adb logcat -d -s AlertaChuva AndroidRuntime:E; adb logcat -c; }
aud2(){ adb shell dumpsys audio | grep -iE 'usage=USAGE_ALARM' | grep -c state:started; }
topo(){ adb shell dumpsys activity activities | grep -m1 topResumedActivity; }
adb root; sleep 4; adb wait-for-device; adb emu geo fix -46.6936 -22.8156; adb shell wm size 1080x2280; adb shell wm density 440; adb shell settings put system screen_off_timeout 600000
echo "== N: telas novas"
adb install -g android/app/build/outputs/apk/debug/app-debug.apk; adb shell dumpsys deviceidle whitelist +$P; adb shell appops set $P REQUEST_INSTALL_PACKAGES allow; adb logcat -c; adb shell am start-foreground-service -n $S -a checar --es ajuste m_fraca=2,m_forte=1,m_raio=1 >/dev/null; sleep 5; adb shell am start -W -n $P/.MainActivity | grep TotalTime; sleep 45; foto n1-agora
adb shell input swipe 540 1800 540 700 400; sleep 2; foto n2-rolado
toca "^Mapa"; sleep 9; foto n3-mapa; toca "^Semana"; sleep 2; foto n4-semana; toca "^Ajustes"; sleep 2; foto n5-ajustes
adb shell input swipe 540 1700 540 500 600; sleep 2; foto n6; toca "^Toque curto"; sleep 1; foto n6-opcao; toca "^Sirene e voz"; sleep 1; toca "^Salvar"; sleep 1; foto n7-salvo; sleep 2
adb shell "cat /data/data/$P/shared_prefs/vigia.xml" | grep -E '"m_|noite|"volume'
echo "== T: alerta com a tela apagada"; adb shell am start-foreground-service -n $S -a checar --es ajuste m_forte=3 >/dev/null; adb shell am start -n $P/.MainActivity >/dev/null; sleep 2; toca "^Ajustes"; adb shell input swipe 540 1500 540 1150 500; sleep 1; toca "^Escolher"; sleep 1; toca "^Chuva forte"; fecha; adb shell input keyevent SLEEP; sleep 16; echo "tocando: $(aud2)"; adb shell dumpsys power | grep -m1 mWakefulness=; topo; foto t1-alerta; toca "^Parar o som"; echo "depois de parar: $(aud2)"; sleep 1; topo
logs
echo "== V: chuva de verdade na tela"; LL=$(python3 android/teste/onde_chove.py fraca 2>/dev/null); echo "local: $LL"; set -- $LL
adb shell input keyevent WAKEUP; adb shell wm dismiss-keyguard; adb shell am start -n $P/.MainActivity >/dev/null; sleep 3; toca "^Agora"
for d in 0 0.12 0.35; do adb shell am start-foreground-service -n $S -a checar --es ajuste m_fraca=1,m_forte=1,m_raio=1 --es lat "' $(python3 -c "print($1-$d)")'" --es lon "' $2'" >/dev/null; sleep 30; foto v-$d; done; logs | grep -E "radar agora|FATAL|pagina|falha|Exception"; adb uninstall $P
if [ -f android/teste/completo ]; then
echo "== B: raios de verdade"; LL=$(python3 android/teste/onde_raio.py); echo "local: $LL"; set -- $LL
adb shell am start-foreground-service -n $S -a checar --es lat "' $1'" --es lon "' $2'" >/dev/null; sleep 45; aud; adb shell am start-foreground-service -n $S -a parar >/dev/null; sleep 3; logs
echo "== C: radar com chuva"; LL=$(python3 android/teste/onde_chove.py 2>/dev/null); echo "local: $LL"; set -- $LL
adb shell am start-foreground-service -n $S -a checar --es lat "' $1'" --es lon "' $2'" >/dev/null; sleep 40; aud; logs
echo "== C2: chuva fraca de dia e de noite"; LL=$(python3 android/teste/onde_chove.py fraca 2>/dev/null); echo "local: $LL"; set -- $LL
for tz in dia noite; do H=$(date -u +%-H); [ $tz = dia ] && alvo=14 || alvo=2; o=$(( (alvo-H+36)%24-12 )); [ $o -ge 0 ] && Z=Etc/GMT-$o || Z=Etc/GMT+$((-o)); adb shell service call alarm 3 s16 $Z >/dev/null; adb shell setprop persist.sys.timezone $Z; adb shell am start-foreground-service -n $S -a checar --es lat "' $1'" --es lon "' $2'" >/dev/null; sleep 25; echo "$tz $(adb shell date)"; logs; done
echo "== C3: noite com nada toca, chuva forte"; LL=$(python3 android/teste/onde_chove.py 2>/dev/null); set -- $LL; adb shell am start-foreground-service -n $S -a checar --es ajuste noiteTudo=true --es lat "' $1'" --es lon "' $2'" >/dev/null; sleep 25; aud; logs
fi
echo "== D: atualiza sozinho, sem toque (versao 2 -> site)"
adb install -g -i $P android/teste/v2.apk; adb shell appops set $P REQUEST_INSTALL_PACKAGES allow; adb shell dumpsys deviceidle whitelist +$P
adb shell am start -W -n $P/.MainActivity >/dev/null; sleep 2; adb shell am force-stop $P; adb shell "sed -i 's#</map>#<int name=\"volume\" value=\"15\" /><int name=\"m_raio\" value=\"0\" /></map>#' /data/data/$P/shared_prefs/vigia.xml"; adb shell am start -W -n $P/.MainActivity >/dev/null; sleep 70; adb shell "cat /data/data/$P/shared_prefs/vigia.xml" | grep -E '"volume|m_raio'; foto d-atualizado; adb shell dumpsys package $P | grep -m1 versionCode; echo "servico: pid $(adb shell pidof $P)"; logs; adb uninstall $P
echo "== E: atualizacao com confirmacao (instalado pelo navegador)"
adb install -g android/teste/v2.apk; adb shell appops set $P REQUEST_INSTALL_PACKAGES allow; adb shell dumpsys deviceidle whitelist +$P
adb shell am start -W -n $P/.MainActivity >/dev/null; sleep 40; foto 4-atualizar; toca '"?Update' ; sleep 15; adb shell dumpsys package $P | grep -m1 versionCode; logs
