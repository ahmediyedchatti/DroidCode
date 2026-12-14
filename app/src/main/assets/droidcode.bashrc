# Managed by DroidCode and rewritten on every start. Put your own settings in ~/.bashrc.

# The Run button calls this: erase the typed line, then run the prepared script.
# The subshell keeps your current folder unchanged.
__dc() {
    printf '\e[1A\r\e[2K'
    ( . /tmp/.droidcode-run )
}

# Compilers installed by the Run button (.NET needs the heap limit on Android).
export RUSTUP_HOME=/opt/rustup PATH="$PATH:/opt/cargo/bin"
export DOTNET_GCHeapHardLimit=1C0000000 DOTNET_CLI_TELEMETRY_OPTOUT=1 DOTNET_NOLOGO=1
export DOTNET_CLI_USE_MSBUILD_SERVER=0 UseSharedCompilation=false

HISTCONTROL=ignoreboth
PS1='\u@droidcode:\w\$ '
command -v starship >/dev/null && eval "$(starship init bash)"
