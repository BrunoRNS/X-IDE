#!/bin/bash
set -u

if (( $# < 3 )) || [[ $2 != -- ]]; then
	echo "Usage: worker-time.sh OUTPUT -- COMMAND [ARG...]" >&2
	exit 64
fi

time_file=$1
shift 2
export LC_ALL=C
TIMEFORMAT='%3U'
exec 3>&2
{ time "$@" 2>&3; } 2>"$time_file"
exit $?
