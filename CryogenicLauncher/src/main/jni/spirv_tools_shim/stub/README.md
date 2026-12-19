Bibliotecas vazias usadas só na hora de linkar o `libcryo_spirv_tools.so`: dão a ele a dependência
`libshaderc_shared.so` (o SONAME do libshaderc.so do LWJGL Android). Não vão para o APK.
No jogo, o gancho de dlopen do LWJGL (lwjgl_dlopen_hook.c) carrega o libshaderc.so real antes do
shim, e o linker do Android resolve a dependência pelo SONAME já carregado.
Geradas com: `clang -shared -nostdlib -Wl,-soname,libshaderc_shared.so` (NDK 25.2, um arquivo vazio).
