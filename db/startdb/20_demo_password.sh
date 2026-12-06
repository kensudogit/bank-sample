#!/bin/bash
# 起動のたびに実行される（gvenzl/oracle-free の /container-entrypoint-startdb.d）。
# 公開環境（Railway）で、README に載っているデモ用パスワードのままログインできないようにする。
# 環境変数 BANK_DEMO_PASSWORD_HASH（pbkdf2_sha256$回数$ソルト$ハッシュ）があれば、db/init で作ったデモ利用者
# （顧客 4 名・窓口・役席 2 名）のパスワードをこのハッシュに置き換える。パスワード自体はこのサービスに置かない。
# 作り方：bash deploy/railway.sh demo-password（ランダムなパスワードを作り、ハッシュだけを oracle に設定する）。
# 未設定なら何もしない（ローカルの docker compose は README のパスワードのまま）。
# ハッシュと違う利用者だけを更新するので、何度起動しても安全（デモ中に変えたパスワードは次の起動で戻る）。
#
# 注意：gvenzl/oracle-free は *.sh を「source」で読み込むため、本体はサブシェルで実行する。
(
  set -uo pipefail
  HASH="${BANK_DEMO_PASSWORD_HASH:-}"
  if [ -z "$HASH" ]; then
    echo "20_demo_password: BANK_DEMO_PASSWORD_HASH is not set; demo users keep the README password."
    exit 0
  fi
  if ! [[ "$HASH" =~ ^pbkdf2_sha256\$[0-9]+\$[A-Za-z0-9+/=]+\$[A-Za-z0-9+/=]+$ ]]; then
    echo "20_demo_password: BANK_DEMO_PASSWORD_HASH has an invalid format; demo passwords unchanged." >&2
    exit 0
  fi
  # ハッシュに含まれる $ をシェルに展開させないよう、printf の引数で SQL に埋め込む
  printf "WHENEVER SQLERROR EXIT FAILURE
SET FEEDBACK ON
ALTER SESSION SET CONTAINER = FREEPDB1;
ALTER SESSION SET CURRENT_SCHEMA = BANK;
UPDATE app_user SET password_hash = '%s', failed_count = 0, locked_until = NULL,
  must_change_password = 0, password_changed_at = CURRENT_TIMESTAMP
  WHERE user_id IN ('yamada', 'sato', 'suzuki', 'takahashi', 'teller1', 'supervisor1', 'supervisor2')
    AND password_hash <> '%s';
COMMIT;
EXIT
" "$HASH" "$HASH" | sqlplus -s / as sysdba && echo "20_demo_password: demo user passwords are set from BANK_DEMO_PASSWORD_HASH." \
    || echo "20_demo_password: failed to set demo user passwords." >&2
)
