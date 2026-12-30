#!/bin/sh
# Gives every service its own MySQL database and its own user, which can reach that database only.
# Runs as the one-shot "db-init" compose service before the services start, on every "docker compose up":
# it is safe to run again. It also moves the tables of installs from before this change out of the old
# shared database (LEGACY_DATABASE) into the database of the service that owns them, data included.
#
# Needs: DB_HOST, MYSQL_ROOT_PASSWORD and one <SERVICE>_DB_PASSWORD per service (see docker-compose.yml).
set -eu

LEGACY="${LEGACY_DATABASE:-ecommerce_app_database}"
export MYSQL_PWD="$MYSQL_ROOT_PASSWORD"

sql() {
  mysql -h "$DB_HOST" -uroot --batch --skip-column-names -e "$1"
}

# Rows in a table, or nothing if the table does not exist.
rows() {
  if [ "$(sql "SELECT COUNT(*) FROM information_schema.tables WHERE table_schema = '$1' AND table_name = '$2'")" = "1" ]; then
    sql "SELECT COUNT(*) FROM \`$1\`.\`$2\`"
  fi
}

# Passwords go into SQL statements, so only plain characters are accepted (openssl rand -hex 24 is fine).
check_password() {
  case "$2" in
    '' | *[!A-Za-z0-9_-]*)
      echo "db-init: set $1 in .env, using only letters, digits, - and _ (e.g. openssl rand -hex 24)" >&2
      exit 1 ;;
  esac
}

# database  user  password-variable  tables-it-owns...
service_database() {
  database=$1 user=$2 password_var=$3
  shift 3
  eval "password=\${$password_var:-}"
  check_password "$password_var" "$password"

  sql "CREATE DATABASE IF NOT EXISTS \`$database\` CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;
       CREATE USER IF NOT EXISTS '$user'@'%' IDENTIFIED BY '$password';
       ALTER USER '$user'@'%' IDENTIFIED BY '$password';
       GRANT ALL PRIVILEGES ON \`$database\`.* TO '$user'@'%';"

  # Tables still in the shared database move over in one statement, so foreign keys between them follow.
  moves=""
  for table in "$@"; do
    old=$(rows "$LEGACY" "$table")
    [ -n "$old" ] || continue
    new=$(rows "$database" "$table")
    if [ -n "$new" ]; then
      if [ "$new" != "0" ]; then
        echo "db-init: $table has rows in both $LEGACY and $database. Merge them by hand, then run again." >&2
        exit 1
      fi
      # an empty copy the service created before its data was moved
      sql "SET FOREIGN_KEY_CHECKS = 0; DROP TABLE \`$database\`.\`$table\`;"
    fi
    moves="$moves${moves:+, }\`$LEGACY\`.\`$table\` TO \`$database\`.\`$table\`"
    echo "db-init: moving $table ($old rows) from $LEGACY to $database"
  done
  if [ -n "$moves" ]; then
    sql "RENAME TABLE $moves"
  fi
  echo "db-init: $database ready for $user"
}

service_database auth_db auth_svc AUTH_DB_PASSWORD user_info
service_database catalog_db catalog_svc CATALOG_DB_PASSWORD \
  catalog_department catalog_category catalog_brand catalog_banner catalog_product catalog_product_image \
  catalog_stock_reservation catalog_stock_reservation_line
service_database order_db order_svc ORDER_DB_PASSWORD customer_order customer_order_item customer_order_refund
service_database seller_db seller_svc SELLER_DB_PASSWORD seller_info
service_database review_db review_svc REVIEW_DB_PASSWORD
service_database wishlist_db wishlist_svc WISHLIST_DB_PASSWORD
service_database discount_db discount_svc DISCOUNT_DB_PASSWORD
service_database recommendation_db recommendation_svc RECOMMENDATION_DB_PASSWORD
service_database notification_db notification_svc NOTIFICATION_DB_PASSWORD
service_database finance_db finance_svc FINANCE_DB_PASSWORD

# Reviews, saved items and discount codes briefly lived in the shared database during development. Their
# services start with fresh tables, so the old ones are dropped when empty and kept (with a warning) if not.
for table in catalog_review catalog_wishlist_item discount_code; do
  count=$(rows "$LEGACY" "$table")
  [ -n "$count" ] || continue
  if [ "$count" = "0" ]; then
    sql "SET FOREIGN_KEY_CHECKS = 0; DROP TABLE \`$LEGACY\`.\`$table\`;"
    echo "db-init: dropped the empty $LEGACY.$table"
  else
    echo "db-init: warning: $LEGACY.$table still has $count rows; left in place" >&2
  fi
done

echo "db-init: done"
