/*
 * Cryogenic Launcher — complemento da API C do SPIRV-Tools para o LWJGL no Android.
 *
 * O libshaderc.so do LWJGL Android (3.4.1) traz o SPIRV-Tools, mas só exporta parte da API C.
 * A classe org.lwjgl.util.shaderc.SPV carrega TODAS as funções de uma vez; o Minecraft 26.4
 * passou a validar o SPIR-V (PipelineValidator -> SPV.spvContextCreate) e o jogo fechava com
 * "A required function is missing: spvSoftwareVersionString".
 *
 * Esta biblioteca é a que o LWJGL abre para o SPV (-Dorg.lwjgl.shaderc.spirv_tools.libname).
 * Ela depende do libshaderc.so (DT_NEEDED), então o dlsym do LWJGL encontra no libshaderc
 * todas as funções que ele já exporta (contexto, validador, otimizador, texto <-> binário),
 * e aqui ficam só as que faltavam: as strings de versão e as opções do fuzzer/redutor.
 * Estas últimas seguem a API do SPIRV-Tools (guardam os valores); o fuzzer e o redutor em si
 * não existem no Android, e o jogo não usa nenhum dos dois.
 */
#include <stdbool.h>
#include <stdint.h>
#include <stdlib.h>

#define EXPORT __attribute__((visibility("default")))

EXPORT const char *spvSoftwareVersionString(void) {
    return "SPIRV-Tools (shaderc, LWJGL Android)";
}

EXPORT const char *spvSoftwareVersionDetailsString(void) {
    return "SPIRV-Tools (shaderc, LWJGL Android) - API complement by Cryogenic Launcher";
}

typedef struct {
    bool has_random_seed;
    uint32_t random_seed;
    uint32_t replay_range;
    uint32_t shrinker_step_limit;
    bool replay_validation_enabled;
    bool fuzzer_pass_validation_enabled;
    bool all_passes_enabled;
} cryo_fuzzer_options;

EXPORT void *spvFuzzerOptionsCreate(void) {
    cryo_fuzzer_options *o = calloc(1, sizeof(*o));
    if (o) o->shrinker_step_limit = 1000; /* padrão do SPIRV-Tools */
    return o;
}
EXPORT void spvFuzzerOptionsDestroy(void *options) { free(options); }
EXPORT void spvFuzzerOptionsEnableReplayValidation(void *options) {
    if (options) ((cryo_fuzzer_options *) options)->replay_validation_enabled = true;
}
EXPORT void spvFuzzerOptionsSetRandomSeed(void *options, uint32_t seed) {
    if (!options) return;
    ((cryo_fuzzer_options *) options)->has_random_seed = true;
    ((cryo_fuzzer_options *) options)->random_seed = seed;
}
EXPORT void spvFuzzerOptionsSetReplayRange(void *options, int32_t range) {
    if (options) ((cryo_fuzzer_options *) options)->replay_range = (uint32_t) range;
}
EXPORT void spvFuzzerOptionsSetShrinkerStepLimit(void *options, uint32_t limit) {
    if (options) ((cryo_fuzzer_options *) options)->shrinker_step_limit = limit;
}
EXPORT void spvFuzzerOptionsEnableFuzzerPassValidation(void *options) {
    if (options) ((cryo_fuzzer_options *) options)->fuzzer_pass_validation_enabled = true;
}
EXPORT void spvFuzzerOptionsEnableAllPasses(void *options) {
    if (options) ((cryo_fuzzer_options *) options)->all_passes_enabled = true;
}

typedef struct {
    uint32_t step_limit;
    bool fail_on_validation_error;
    uint32_t target_function;
} cryo_reducer_options;

EXPORT void *spvReducerOptionsCreate(void) {
    cryo_reducer_options *o = calloc(1, sizeof(*o));
    if (o) o->step_limit = 2500; /* padrão do SPIRV-Tools */
    return o;
}
EXPORT void spvReducerOptionsDestroy(void *options) { free(options); }
EXPORT void spvReducerOptionsSetStepLimit(void *options, uint32_t limit) {
    if (options) ((cryo_reducer_options *) options)->step_limit = limit;
}
EXPORT void spvReducerOptionsSetFailOnValidationError(void *options, bool fail) {
    if (options) ((cryo_reducer_options *) options)->fail_on_validation_error = fail;
}
EXPORT void spvReducerOptionsSetTargetFunction(void *options, uint32_t target) {
    if (options) ((cryo_reducer_options *) options)->target_function = target;
}
