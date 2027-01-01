# usage: safe-restart.sh check | safe-restart.sh go <first 16 of the jar's sha256> <backup name>
A=/srv/zenith/accounts/acc101; J=$A/plugins/zenith-pilot-0.1.0.jar; C=$A/plugins/config; L=$A/log/latest.log; z="sudo -u zenith tmux -L acc101"
line() { sudo grep -a 'FlyModule\] fly y=' $L | tail -1; }
val() { sed -nE "s/.* $1=(-?[0-9.]+).*/\1/p" <<< "$2"; }
hide() { sed -E "s/ [xz]=-?[0-9.]+//g; s/-?[0-9]{5,}(\.[0-9]+)?/#/g" | cut -c12-20,48-250; }
say() { $z send-keys -t zenith C-u; $z send-keys -t zenith -l "$1"; $z send-keys -t zenith Enter; }
# Good to be in the air with: a line from the last 20 seconds, high up, healthy, with spare elytras, and flying.
fit() {
  local l="$1" t; t=$(date -d "$(sed -nE 's,^\[([0-9]+)/([0-9]+)/([0-9]+) ([0-9:]+)\].*,\1-\2-\3 \4,p' <<< "$l")" +%s 2>/dev/null) || { echo "no flight line"; return 1; }
  [ $(( $(date +%s) - t )) -le 20 ] || { echo "the last flight line is old"; return 1; }
  awk -v y="$(val y "$l")" -v hp="$(val hp "$l")" -v e="$(val elytras "$l")" -v f="$(val food "$l")" 'BEGIN{ if (y+0<300) {print "too low"; exit 1} if (hp+0<18) {print "hurt"; exit 1} if (e+0<2) {print "few elytras"; exit 1} if (f+0<10) {print "hungry"; exit 1} }' || return 1
  grep -qE "[|] (Flying${2:+|Climbing})" <<< "$l" || { echo "not in normal flight"; return 1; }
}
strangers() { sudo tail -n 4000 $L | grep -aiE 'stranger' | grep -avE 'FlyModule\] fly y=' | tail -2 | hide; }
before=$(line); echo "before: $(hide <<< "$before")"; s=$(strangers); [ -n "$s" ] && echo "about strangers: $s"
fit "$before" || { echo "NOT SAFE NOW, nothing touched"; exit 1; }
echo "safe to restart"; [ "$1" = go ] || exit 0

B=/srv/zenith/$3
[ "$(sha256sum /tmp/zp-new.jar | cut -c1-16)" = "$2" ] || { echo "wrong file, nothing touched"; exit 1; }
sudo mkdir -m 700 $B || exit 1
sudo cp -a $J $A/config.json $C/zenith-pilot.json $C/zenith-pilot/task.json $C/zenith-pilot/website.json $C/zenith-pilot/finds.txt $B/ || { echo "backup failed, nothing touched"; exit 1; }
# Files that only newer versions have.
for f in kept-patterns.json portals.txt; do sudo test ! -e $C/zenith-pilot/$f || sudo cp -a $C/zenith-pilot/$f $B/ || { echo "backup failed, nothing touched"; exit 1; }; done
swap() { # logs out first, so nothing can happen to it while the program is off
  date +%T; say 'pilot logout'; sleep 5; sudo systemctl stop zenith@acc101; sleep 1
  pgrep -u zenith java > /dev/null && { echo "still running, stopped here"; exit 1; }
  sudo install -o zenith -g zenith -m 640 "$1" $J; sudo systemctl start zenith@acc101
  for i in $(seq 1 25); do sudo grep -aq 'Website on' $L && sudo grep -aq 'connect. command to log in' $L && break; sleep 1; done; sleep 2
  say 'pilot start'; date +%T
}
ok() { # flying again, with nothing gone
  local l; for i in $(seq 1 40); do l=$(line); [ -n "$l" ] && fit "$l" after > /dev/null && break; sleep 1; done
  for i in 1 2 3; do sleep 6; l=$(line); echo "after: $(hide <<< "$l")"; fit "$l" after || return 1; done
  for k in elytras rockets; do awk -v a="$(val $k "$before")" -v b="$(val $k "$l")" -v k=$k 'BEGIN{ if (b+0 < a-3 || (k=="elytras" && b+0<a+0)) {print k " went from " a " to " b; exit 1} }' || return 1; done
}
swap /tmp/zp-new.jar
if ok; then echo "RESTART OK"; else
  echo "SOMETHING IS WRONG, going back to the old version"; sudo grep -aE 'Exception|ERROR|isconnect' $L | grep -avi token | hide | tail -6
  swap $B/zenith-pilot-0.1.0.jar; ok && echo "OLD VERSION FLIES AGAIN" || { say 'pilot logout'; echo "LOGGED OUT, needs a look"; }
fi
curl -s -m 5 -o /dev/null -w "website %{http_code}\n" http://127.0.0.1:8642/
