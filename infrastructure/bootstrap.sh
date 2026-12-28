#!/bin/sh
set -eu
# Shared values are copied only into the volumes of the callers that need them.
key() {
    if [ ! -s "$1" ]; then
        od -An -N32 -tx1 /dev/urandom | tr -d ' \n' > "$1"
    fi
    chmod 444 "$1"
}
key /keys/db/admin
key /keys/rabbit/broker
key /keys/db/operator
key /keys/provider/token
for service in merchants catalog orders payments shipping erp notifications; do
    key "/keys/db/$service"
    key "/keys/$service/inbound"
    cp "/keys/db/$service" "/keys/$service/db"
    cp /keys/db/operator "/keys/$service/operator"
    cp /keys/rabbit/broker "/keys/$service/broker"
done
cp /keys/provider/token /keys/payments/provider
for target in merchants payments catalog; do
    cp "/keys/$target/inbound" "/keys/orders/$target"
done

cp /keys/orders/inbound /keys/shipping/orders
