# O build roda na arquitetura do runner (BUILDPLATFORM). Sob emulacao QEMU o Node
# em arm64 quebra com "Illegal instruction" e o job de release fica travado.
FROM --platform=$BUILDPLATFORM node:22-alpine AS deps
WORKDIR /app

COPY package*.json ./
RUN npm ci

# Binarios nativos (sharp) da arquitetura de destino, baixados sem emulacao.
FROM --platform=$BUILDPLATFORM node:22-alpine AS native-deps
ARG TARGETARCH
WORKDIR /app

COPY package*.json ./
RUN npm_cpu="$TARGETARCH"     && if [ "$TARGETARCH" = "amd64" ]; then npm_cpu=x64; fi     && npm ci --omit=dev --ignore-scripts --os=linux --libc=musl --cpu="$npm_cpu"

FROM --platform=$BUILDPLATFORM node:22-alpine AS builder
WORKDIR /app

COPY --from=deps /app/node_modules ./node_modules
COPY . .

ARG NEXT_PUBLIC_GOOGLE_CLIENT_ID
ARG NEXT_PUBLIC_API_URL=http://localhost:8080
ARG NEXT_PUBLIC_APP_VERSION=
ENV NEXT_PUBLIC_GOOGLE_CLIENT_ID=${NEXT_PUBLIC_GOOGLE_CLIENT_ID}
ENV NEXT_PUBLIC_API_URL=${NEXT_PUBLIC_API_URL}
ENV NEXT_PUBLIC_APP_VERSION=${NEXT_PUBLIC_APP_VERSION}

RUN npm run build

FROM node:22-alpine AS runner
WORKDIR /app

ENV NODE_ENV=production
ENV PORT=3000
ENV HOSTNAME=0.0.0.0

RUN apk upgrade --no-cache \
    && rm -rf /usr/local/lib/node_modules/npm /usr/local/bin/npm /usr/local/bin/npx \
    && addgroup --system --gid 1001 nodejs \
    && adduser --system --uid 1001 nextjs

COPY --from=builder --chown=nextjs:nodejs /app/.next/standalone ./
COPY --from=builder --chown=nextjs:nodejs /app/.next/static ./.next/static
# Troca os binarios nativos do runner de build pelos da arquitetura de destino.
RUN rm -rf ./node_modules/@img
COPY --from=native-deps --chown=nextjs:nodejs /app/node_modules/@img ./node_modules/@img

USER nextjs
EXPOSE 3000

CMD ["node", "server.js"]
