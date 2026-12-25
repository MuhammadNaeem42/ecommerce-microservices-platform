# Development image: runs the CRA dev server (docker compose mounts ./client over /usr/src/app).
# react-scripts 3.x (webpack 4) needs Node 16 or older.
FROM node:16

WORKDIR /usr/src/app

COPY ./client/package.json ./client/yarn.lock ./
RUN yarn install --frozen-lockfile --ignore-engines --network-timeout 600000

COPY ./client .

CMD [ "yarn", "start_docker_dev" ]
