add_library(hook_impl SHARED hook_impl.cpp hook_impl.h hook_impl_params.h)

target_compile_options(hook_impl PRIVATE -Wall -Wextra)
target_link_libraries(hook_impl linkernsbypass log)
target_include_directories(hook_impl PRIVATE ../../include)
set_target_properties(hook_impl PROPERTIES CXX_VISIBILITY_PRESET hidden)

add_library(main_hook SHARED main_hook.c)

target_compile_options(main_hook PRIVATE -Wall -Wextra)
target_link_options(main_hook PRIVATE -z global)
target_link_libraries(main_hook hook_impl)
set_target_properties(main_hook PROPERTIES CXX_VISIBILITY_PRESET hidden)

add_library(file_redirect_hook SHARED file_redirect_hook.c)

target_compile_options(file_redirect_hook PRIVATE -Wall -Wextra)
target_link_options(file_redirect_hook PRIVATE -z global)
target_link_libraries(file_redirect_hook hook_impl)
set_target_properties(file_redirect_hook PROPERTIES CXX_VISIBILITY_PRESET hidden)

add_library(gsl_alloc_hook SHARED gsl_alloc_hook.c)

target_compile_options(gsl_alloc_hook PRIVATE -Wall -Wextra)
target_link_options(gsl_alloc_hook PRIVATE -z global)
target_link_libraries(gsl_alloc_hook hook_impl)
set_target_properties(gsl_alloc_hook PROPERTIES CXX_VISIBILITY_PRESET hidden)

# These three forwarding DSOs have no mutable data after RELRO. NDK24/lld
# rounds terminal RELRO to common-page-size without padding the final LOAD.
# With common=16K, Android 12-14 on 4K pages can mprotect beyond the reserved
# mapping and fail with ENOMEM. Keep 16K LOAD alignment, but end this terminal
# protection at 4K. Rounding it up on 16K devices protects no writable state.
# Do not apply this to hook_impl: its mutable globals require 16K separation.
foreach(stateless_hook main_hook file_redirect_hook gsl_alloc_hook)
    target_link_options(${stateless_hook} PRIVATE "-Wl,-z,common-page-size=4096")
endforeach()
