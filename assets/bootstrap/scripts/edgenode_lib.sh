#!/system/bin/sh
# EdgeNode Shared Process, Metadata & Socket Ownership Library (POSIX ash/mksh compatible, fail-closed)

en_is_mock_proc() {
  [ "${_is_prod:-1}" = "0" ] && [ "${EDGENODE_TEST_MODE:-0}" = "1" ] && [ "${PROC_DIR:-/proc}" != "/proc" ]
}

en_read_ticks() {
  _p="$1"
  [ -r "$PROC_DIR/$_p/stat" ] || { echo ""; return 1; }
  _s=$(cat "$PROC_DIR/$_p/stat" 2>/dev/null || true)
  [ -n "$_s" ] || { echo ""; return 1; }
  _af=${_s##*)}
  set -- $_af
  [ -n "${20:-}" ] || { echo ""; return 1; }
  echo "${20}"
}

en_read_uid() {
  _p="$1"
  [ -r "$PROC_DIR/$_p/status" ] || { echo ""; return 1; }
  _u=$("$BB" awk '/^Uid:/{print $2; exit}' "$PROC_DIR/$_p/status" 2>/dev/null || true)
  case "$_u" in ''|*[!0-9]*) echo ""; return 1 ;; esac
  echo "$_u"
}

en_read_cmdline() {
  _p="$1"
  [ -r "$PROC_DIR/$_p/cmdline" ] || { echo ""; return 1; }
  "$BB" tr '\000' ' ' < "$PROC_DIR/$_p/cmdline" 2>/dev/null || true
}

en_pid_alive() {
  _p="$1"
  case "$_p" in ''|0|1|*[!0-9]*) return 1 ;; esac
  [ -d "$PROC_DIR/$_p" ] || return 1
  if en_is_mock_proc; then
    [ ! -f "$PROC_DIR/$_p/.dead" ]
    return $?
  fi
  kill -0 "$_p" 2>/dev/null
}

en_signal_pid() {
  _sig="$1"; _p="$2"
  case "$_p" in ''|0|1|*[!0-9]*) return 1 ;; esac
  if en_is_mock_proc; then
    [ -d "$PROC_DIR/$_p" ] || return 1
    printf '%s\n' "$_sig" >> "$PROC_DIR/$_p/.signals"
    if [ "$_sig" = "TERM" ] && [ ! -f "$PROC_DIR/$_p/.ignore_term" ]; then
      : > "$PROC_DIR/$_p/.dead"
    fi
    return 0
  fi
  kill "-$_sig" "$_p" 2>/dev/null
}

en_readlink() {
  "$BB" readlink "$1" 2>/dev/null || echo ""
}

en_realpath() {
  "$BB" realpath "$1" 2>/dev/null || echo ""
}

en_write_managed() {
  _pf="$1"; _mf="$2"; _p="$3"; _match="$4"; _rf="${5:-}"; _ns="${6:-}"
  [ ! -L "$_pf" ] && [ ! -L "$_mf" ] || return 1
  en_pid_alive "$_p" || return 1
  _t=$(en_read_ticks "$_p" || true)
  _u=$(en_read_uid "$_p" || true)
  _cmd=$(en_read_cmdline "$_p" || true)
  [ -n "$_t" ] && [ -n "$_u" ] && [ -n "$_match" ] || return 1
  case "$_cmd" in
    *"$_match"*) ;;
    *) return 1 ;;
  esac
  _rf_real=""
  if [ -n "$_rf" ]; then
    _rf_real=$(en_realpath "$_rf")
    _lr=$(en_readlink "$PROC_DIR/$_p/root")
    _p1ns=$(en_readlink "$PROC_DIR/1/ns/mnt")
    _lns=$(en_readlink "$PROC_DIR/$_p/ns/mnt")
    [ -n "$_rf_real" ] && [ "$_lr" = "$_rf_real" ] || return 1
    [ -n "$_ns" ] && [ -n "$_p1ns" ] && [ "$_lns" = "$_ns" ] && [ "$_lns" != "$_p1ns" ] || return 1
  fi
  _pt="${_pf}.tmp.$$"
  _mt="${_mf}.tmp.$$"
  printf '%s\n' "$_p" > "$_pt" || { rm -f "$_pt"; return 1; }
  {
    printf 'PID=%s\nTICKS=%s\nUID=%s\nMATCH=%s\n' "$_p" "$_t" "$_u" "$_match" &&
    if [ -n "$_rf_real" ]; then printf 'ROOTFS=%s\n' "$_rf_real"; fi &&
    if [ -n "$_ns" ]; then printf 'NS=%s\n' "$_ns"; fi
  } > "$_mt" || { rm -f "$_pt" "$_mt"; return 1; }
  chmod 600 "$_pt" "$_mt" 2>/dev/null || true
  mv -f "$_mt" "$_mf" && mv -f "$_pt" "$_pf" || { rm -f "$_pt" "$_mt"; return 1; }
  return 0
}

en_verify_managed() {
  _pf="$1"; _mf="$2"; _expect="$3"; _expect_rf="${4:-}"
  [ -f "$_pf" ] && [ ! -L "$_pf" ] || return 1
  [ -f "$_mf" ] && [ ! -L "$_mf" ] || return 1
  _p=$(cat "$_pf" 2>/dev/null || true)
  case "$_p" in ''|0|1|*[!0-9]*) return 1 ;; esac
  en_pid_alive "$_p" || return 1
  _mp=""; _mt=""; _mu=""; _mm=""; _mrf=""; _mns=""
  while IFS='=' read -r _k _v; do
    case "$_k" in
      PID) _mp="$_v" ;;
      TICKS) _mt="$_v" ;;
      UID) _mu="$_v" ;;
      MATCH) _mm="$_v" ;;
      ROOTFS) _mrf="$_v" ;;
      NS) _mns="$_v" ;;
    esac
  done < "$_mf"
  [ "$_mp" = "$_p" ] && [ -n "$_mt" ] && [ -n "$_mu" ] && [ -n "$_expect" ] && [ "$_mm" = "$_expect" ] || return 1
  [ "$(en_read_ticks "$_p" || true)" = "$_mt" ] || return 1
  [ "$(en_read_uid "$_p" || true)" = "$_mu" ] || return 1
  _cmd=$(en_read_cmdline "$_p" || true)
  case "$_cmd" in
    *"$_expect"*) ;;
    *) return 1 ;;
  esac
  if [ -n "$_expect_rf" ]; then
    _rf_real=$(en_realpath "$_expect_rf")
    _lr=$(en_readlink "$PROC_DIR/$_p/root")
    _p1ns=$(en_readlink "$PROC_DIR/1/ns/mnt")
    _lns=$(en_readlink "$PROC_DIR/$_p/ns/mnt")
    [ -n "$_rf_real" ] && [ "$_mrf" = "$_rf_real" ] && [ "$_lr" = "$_rf_real" ] || return 1
    [ -n "$_mns" ] && [ -n "$_p1ns" ] && [ "$_lns" = "$_mns" ] && [ "$_lns" != "$_p1ns" ] || return 1
  fi
  return 0
}

en_port_listen_inodes() {
  _port="$1"
  _bind="${2:-any}"
  _has_net=0
  [ -r "$PROC_DIR/net/tcp" ] && _has_net=1
  [ -r "$PROC_DIR/net/tcp6" ] && _has_net=1
  [ "$_has_net" = "1" ] || return 2
  _phex=$("$BB" awk -v p="$_port" 'BEGIN{printf "%04X", p+0}')
  _ip4hex=""
  if [ "$_bind" != "any" ]; then
    _ip4hex=$("$BB" awk -v ip="$_bind" 'BEGIN{n=split(ip,a,"."); if(n==4) printf "%02X%02X%02X%02X", a[4]+0, a[3]+0, a[2]+0, a[1]+0}')
  fi
  {
    if [ -r "$PROC_DIR/net/tcp" ]; then
      "$BB" awk -v ph="$_phex" -v ih="$_ip4hex" '
        NR>1 && $4=="0A" {
          split($2, lp, ":")
          if (toupper(lp[2]) == ph && (ih == "" || toupper(lp[1]) == ih) && $10 != "" && $10 != "0") print $10
        }
      ' "$PROC_DIR/net/tcp" 2>/dev/null
    fi
    if [ -r "$PROC_DIR/net/tcp6" ]; then
      "$BB" awk -v ph="$_phex" -v ih="$_ip4hex" -v bind="$_bind" '
        NR>1 && $4=="0A" {
          split($2, lp, ":")
          addr = toupper(lp[1])
          if (toupper(lp[2]) == ph && $10 != "" && $10 != "0") {
            if (bind == "any") {
              print $10
            } else if (bind == "127.0.0.1" && (addr == "00000000000000000000000001000000" || addr == "0000000000000000FFFF00000100007F")) {
              print $10
            } else if (ih != "" && addr == ("0000000000000000FFFF0000" ih)) {
              print $10
            }
          }
        }
      ' "$PROC_DIR/net/tcp6" 2>/dev/null
    fi
  } | "$BB" awk '!seen[$0]++'
  return 0
}

en_pid_fd_matches_inodes() {
  _cand="$1"; _inodes="$2"
  [ -d "$PROC_DIR/$_cand/fd" ] && [ -r "$PROC_DIR/$_cand/fd" ] || return 2
  for _fd in "$PROC_DIR/$_cand"/fd/*; do
    [ -e "$_fd" ] || [ -L "$_fd" ] || continue
    _lnk=$(en_readlink "$_fd")
    case "$_lnk" in
      socket:\[*\])
        _ino=${_lnk#socket:\[}
        _ino=${_ino%\]}
        case " $_inodes " in
          *" $_ino "*) return 0 ;;
        esac
        ;;
    esac
  done
  return 1
}

en_pid_owns_socket() {
  _pid="$1"; _port="$2"; _bind="${3:-any}"; _allow_child="${4:-0}"; _child_match="${5:-}"
  _inodes_raw=$(en_port_listen_inodes "$_port" "$_bind")
  _rc=$?
  [ "$_rc" -eq 0 ] || return "$_rc"
  _inodes=$(printf '%s' "$_inodes_raw" | "$BB" tr '\n' ' ')
  case "$_inodes" in
    *[0-9]*) ;;
    *) return 1 ;;
  esac
  en_pid_fd_matches_inodes "$_pid" "$_inodes"
  _frc=$?
  [ "$_frc" -eq 0 ] && return 0
  [ "$_frc" -eq 2 ] && return 2
  if [ "$_allow_child" = "1" ]; then
    _puid=$(en_read_uid "$_pid" || true)
    for _st in "$PROC_DIR"/[0-9]*/status; do
      [ -r "$_st" ] || continue
      _cp=${_st%/status}
      _cp=${_cp##*/}
      [ "$_cp" = "$_pid" ] && continue
      _pp=$("$BB" awk '/^PPid:/{print $2; exit}' "$_st" 2>/dev/null || true)
      [ "$_pp" = "$_pid" ] || continue
      if [ -n "$_puid" ]; then
        _cu=$(en_read_uid "$_cp" || true)
        [ "$_cu" = "$_puid" ] || continue
      fi
      if [ -n "$_child_match" ]; then
        _ccmd=$(en_read_cmdline "$_cp" || true)
        case "$_ccmd" in
          *"$_child_match"*) ;;
          *) continue ;;
        esac
      fi
      en_pid_fd_matches_inodes "$_cp" "$_inodes" && return 0
    done
  fi
  return 1
}

en_port_any_listener() {
  _port="$1"; _bind="${2:-any}"
  _inodes=$(en_port_listen_inodes "$_port" "$_bind")
  _rc=$?
  if [ "$_rc" -eq 0 ]; then
    case "$_inodes" in
      *[0-9]*) return 0 ;;
      *) return 1 ;;
    esac
  fi
  if [ "$_bind" = "any" ]; then
    ss -ltn 2>/dev/null | "$BB" awk -v p=":$_port" '$1=="LISTEN" && length($4)>=length(p) && substr($4, length($4)-length(p)+1)==p {f=1; exit} END{exit !f}'
  else
    ss -ltn 2>/dev/null | "$BB" awk -v b="$_bind:$_port" '$1=="LISTEN" && $4==b {f=1; exit} END{exit !f}'
  fi
}

en_stop_managed() {
  _pf="$1"; _mf="$2"; _expect="$3"; _name="$4"; _prefix="$5"; _expect_rf="${6:-}"
  if [ ! -e "$_pf" ] && [ ! -L "$_pf" ] && [ ! -e "$_mf" ] && [ ! -L "$_mf" ]; then
    echo "[$_prefix] $_name stopped"
    return 0
  fi
  if ! en_verify_managed "$_pf" "$_mf" "$_expect" "$_expect_rf"; then
    echo "[$_prefix] ERROR: $_name pid metadata unverified; refusing blind kill" >&2
    return 1
  fi
  _p=$(cat "$_pf")
  _mt=$(en_read_ticks "$_p" || true)
  # Re-verify immediately before TERM
  en_verify_managed "$_pf" "$_mf" "$_expect" "$_expect_rf" || {
    echo "[$_prefix] ERROR: $_name identity changed before TERM; aborting" >&2
    return 1
  }
  en_signal_pid TERM "$_p" || true
  _tries=30
  if en_is_mock_proc; then _tries=3; fi
  _i=0
  while [ "$_i" -lt "$_tries" ]; do
    if ! en_pid_alive "$_p"; then
      rm -f "$_pf" "$_mf"
      echo "[$_prefix] $_name stopped"
      return 0
    fi
    _cur_t=$(en_read_ticks "$_p" || true)
    if [ -n "$_mt" ] && [ -n "$_cur_t" ] && [ "$_cur_t" != "$_mt" ]; then
      rm -f "$_pf" "$_mf"
      echo "[$_prefix] $_name stopped"
      return 0
    fi
    if en_is_mock_proc; then
      _i=$((_i + 1))
    else
      "$BB" usleep 100000 2>/dev/null || sleep 1
      _i=$((_i + 1))
    fi
  done
  echo "[$_prefix] ERROR: $_name pid $_p did not exit after TERM; preserving metadata" >&2
  return 1
}
