#!/usr/bin/env bash
# Runs every Pie flow on the emulator against a local stand-in for the Sheet
# (apps-script/test/server.js: the real Code.gs on in-memory Sheets), and screenshots each screen.
set -x
APP=app/build/outputs/apk/debug/app-debug.apk
TEST=app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
RUNNER=com.shreyas.pie.test/androidx.test.runner.AndroidJUnitRunner
mkdir -p ui-out
node apps-script/test/server.js 8080 > ui-out/server.log 2>&1 &
SERVER=$!
adb wait-for-device
until [ "$(adb shell getprop sys.boot_completed | tr -d '\r')" = "1" ]; do sleep 3; done
sleep 40   # let System UI settle so its "not responding" box doesn't cover screenshots
adb shell settings put global hide_error_dialogs 1
adb shell am broadcast -a android.intent.action.CLOSE_SYSTEM_DIALOGS
adb shell settings put system screen_off_timeout 1800000
adb shell svc power stayon true
adb install -r -g "$APP"
adb install -r "$TEST"
curl -s http://127.0.0.1:8080/exec | tee ui-out/server-up.txt
run() { adb shell am instrument -w -r -e class "com.shreyas.pie.PieFlowTest#$1" "$RUNNER" | tee -a ui-out/instrument.txt; }

run a_firstRunIsJustEmailAndPassword
run b_expenseShowsWordsAndReadsBackBeforeSaving
run c_calculatorAndABigIncomeGetsASecondLook
run d_aDoubleTapIsCaught
run e_historyTotalsEditAndDelete
run f_offlineEntriesWaitOnThePhoneThenGoUp
run g_theSheetIsTheTruthAndAChangedPasswordAsksAgain
run h_aSecondPersonGetsTheirOwnTabAndShreyasComesBack
run i_shortcutsOpenTheRightScreen
run j_customCategoriesAndRestart
run k_cardBillsAreRemindersOnly

adb pull /sdcard/Android/data/com.shreyas.pie/files/shots ui-out/
adb shell run-as com.shreyas.pie cat files/pie.json > ui-out/pie.json || true
curl -s http://127.0.0.1:8080/debug/sheet > ui-out/sheet.json || true
kill $SERVER || true
adb logcat -d > ui-out/logcat.txt
grep -E "FATAL EXCEPTION" -A14 ui-out/logcat.txt | grep -B2 -A12 "Process: com.shreyas.pie" | head -80 > ui-out/crashes.txt
grep -E "ANR in com.shreyas" -A6 ui-out/logcat.txt >> ui-out/crashes.txt
cat ui-out/crashes.txt
grep -E "^(OK|FAILURES|Tests run)" ui-out/instrument.txt
if grep -qE "FAILURES!!!|Process crashed|INSTRUMENTATION_FAILED|shortMsg=" ui-out/instrument.txt; then echo "UI FLOW FAILED"; exit 1; fi
if [ -s ui-out/crashes.txt ]; then echo "APP CRASHED"; exit 1; fi
echo "UI FLOW PASSED"
