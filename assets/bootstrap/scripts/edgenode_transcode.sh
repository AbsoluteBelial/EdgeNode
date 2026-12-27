#!/data/data/com.termux/files/usr/bin/bash
# EdgeNode Hardware MediaCodec Batch Transcoder (Termux Companion)
set -euo pipefail
CODEC="hevc"; BITRATE="8M"; SCALE="1080p"; BATCH=0
while [ $# -gt 0 ]; do
  case "$1" in
    --codec|-c) CODEC="$2"; shift 2 ;;
    --bitrate|-b) BITRATE="$2"; shift 2 ;;
    --scale|-s) SCALE="$2"; shift 2 ;;
    --batch) BATCH=1; shift ;;
    *) shift ;;
  esac
done
case "$CODEC" in
  hevc) VENC="hevc_mediacodec"; VTAG="-tag:v hvc1" ;;
  h264) VENC="h264_mediacodec"; VTAG="" ;;
  av1)  VENC="av1_mediacodec";  VTAG="" ;;
  *) echo "Unsupported codec: $CODEC" >&2; exit 2 ;;
esac
VF=""
[ "$SCALE" = "1080p" ] && VF="-vf scale=-2:1080"
[ "$SCALE" = "720p" ] && VF="-vf scale=-2:720"
IN_DIR="/sdcard/Workstation/media/in"
OUT_DIR="/sdcard/Workstation/media/out"
mkdir -p "$IN_DIR" "$OUT_DIR"
count=0
for f in "$IN_DIR"/*.mp4 "$IN_DIR"/*.mov "$IN_DIR"/*.mkv; do
  [ -f "$f" ] || continue
  base=$(basename "$f")
  out="$OUT_DIR/${base%.*}_${CODEC}.mp4"
  ffmpeg -y -i "$f" -c:v "$VENC" -b:v "$BITRATE" $VF $VTAG -c:a aac -b:a 192k -movflags +faststart "$out"
  count=$((count + 1))
done
echo "[edgenode-transcode] completed $count file(s) -> $OUT_DIR"
