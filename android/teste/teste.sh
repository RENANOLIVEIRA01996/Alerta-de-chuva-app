#!/bin/bash
# Teste real: instala, sai do app, bloqueia a tela e confere se a sirene toca.
P=br.app.alertadechuva; S=$P/.VigiaService; mkdir -p saida
aud(){ adb shell dumpsys audio | grep -iE "USAGE_ALARM.*state:started|state:started.*USAGE_ALARM" | head -3; }
adb root; sleep 4; adb wait-for-device
adb install -r -g "$1"; adb shell dumpsys deviceidle whitelist +$P
adb emu geo fix -46.79575 -22.87914
adb logcat -c; adb shell am start -W -n $P/.MainActivity; sleep 45
adb exec-out screencap -p > saida/1-aberto.png
adb shell uiautomator dump /sdcard/u.xml >/dev/null; adb pull /sdcard/u.xml saida/ui.xml
XY=$(python3 -c "
import re;s=open('saida/ui.xml').read()
m=re.search(r'text=\"Testar alerta[^>]*bounds=\"\[(\d+),(\d+)\]\[(\d+),(\d+)\]',s);a=list(map(int,m.groups()));print((a[0]+a[2])//2,(a[1]+a[3])//2)")
echo "== TESTE 1: botao, app tirado dos recentes, tela apagada"
adb shell input tap $XY; sleep 2; adb shell input keyevent HOME
T=$(adb shell dumpsys activity recents | grep -oE "Task\{[^ ]+ #[0-9]+ [^}]*$P" | grep -oE "#[0-9]+" | head -1 | tr -d '#'); echo "tarefa $T"
adb shell am stack remove $T; adb shell input keyevent SLEEP; sleep 17
echo "activities do app: $(adb shell dumpsys activity activities | grep -c "ActivityRecord.*$P")"
echo "audio:"; aud; adb shell input keyevent WAKEUP; sleep 1; adb exec-out screencap -p > saida/2-tocando.png; sleep 20
echo "== TESTE 2: radar real, em lugar onde esta chovendo agora"
LL=$(python3 android/teste/onde_chove.py); echo "local com chuva: $LL"
set -- $LL; adb shell am start-foreground-service -n $S -a checar --es lat " $1" --es lon " $2"; sleep 14; aud; adb shell am start-foreground-service -n $S -a parar; sleep 12
echo "== TESTE 3: processo morto pelo sistema, alarme acorda"
adb shell am kill $P; adb shell kill -9 $(adb shell pidof $P); sleep 8; echo "pid novo: $(adb shell pidof $P)"
adb shell dumpsys alarm | grep -A3 "$P" | head -12
echo "== log"; adb logcat -d -s AlertaChuva AndroidRuntime | tail -80
