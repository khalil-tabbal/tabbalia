FROM golang:1.27.5-alpine@sha256:8a75a689dd0c842764e6df05ff6d8a06fd2c2824f3668352f747bef28e6b39fa AS build
WORKDIR /src
COPY go.mod go.sum ./
RUN go mod download
COPY *.go join.html ./
RUN CGO_ENABLED=0 go build -trimpath -ldflags="-s -w" -o /out/tabbalia-server . && mkdir /out/data

# No shell, no package manager, no administrator.
FROM gcr.io/distroless/static-debian13:nonroot@sha256:8ce6dd87e9823c5b48dcfb2c8604714ccb351ce59607327bcc4957448da279b5
COPY --from=build /out/tabbalia-server /tabbalia-server
COPY --from=build --chown=nonroot:nonroot /out/data /data
VOLUME /data
EXPOSE 8443
ENTRYPOINT ["/tabbalia-server"]
