#!/bin/sh
set -eu
cd "$(dirname "$0")/.."
export HK_TEST_VECTOR_PASSWORD="$(openssl rand -hex 32)"
export HK_VECTOR_PASSWORD="$HK_TEST_VECTOR_PASSWORD"
export POSTGRES_PASSWORD="$(openssl rand -hex 32)"
container=$(docker run -d --rm -e POSTGRES_PASSWORD -e HK_VECTOR_PASSWORD -e POSTGRES_DB=housekeeper_vectors \
  -p 127.0.0.1::5432 -v "$PWD/deploy/init-vectors.sql:/docker-entrypoint-initdb.d/10-vectors.sql:ro" pgvector/pgvector:pg17)
trap 'docker stop "$container" >/dev/null' EXIT
port=$(docker port "$container" 5432/tcp | cut -d: -f2)
export HK_TEST_VECTOR_URL="jdbc:postgresql://127.0.0.1:$port/housekeeper_vectors"
for n in $(seq 1 40); do
  if docker exec "$container" pg_isready -h 127.0.0.1 -q; then break; fi
  sleep 1
done
docker exec "$container" psql -U postgres -d housekeeper_vectors -c "SELECT extversion FROM pg_extension WHERE extname='vector'"
cd backend
mvn -B -ntp -Dtest=AssistantTest "$@" test
HK_ISOLATED_VECTOR_TEST=true mvn -B -ntp "$@" -Dtest=VectorBatchTest test
