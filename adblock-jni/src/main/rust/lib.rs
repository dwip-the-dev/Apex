//! JNI Bridge for Brave's adblock-rust
//! Provides native ad blocking capabilities to Apex Browser

use adblock::{Engine, CompiledFilter, FilterSet, FilterList};
use jni::objects::{JClass, JString, JObject, JByteArray, JLongArray};
use jni::sys::{jlong, jboolean, jint, jbyte};
use jni::JNIEnv;
use once_cell::sync::Lazy;
use std::sync::{Mutex, Arc};
use std::collections::HashMap;

/// Global engine instance
static ENGINE: Lazy<Mutex<Option<Engine>>> = Lazy::new(|| Mutex::new(None));

/// Compiled rules cache
static COMPILED_RULES: Lazy<Mutex<HashMap<String, Arc<CompiledFilter>>>> = Lazy::new(|| Mutex::new(HashMap::new()));

/// Rule types for matching
#[repr(i32)]
#[derive(Clone, Copy, Debug, PartialEq)]
pub enum RuleType {
    None = 0,
    Tracker = 1,
    Ad = 2,
    Annoyance = 3,
    Malware = 4,
    Social = 5,
}

/// Check result from URL matching
#[derive(Clone, Debug)]
pub struct CheckResult {
    pub matched: bool,
    pub rule_type: RuleType,
    pub https_upgrade: bool,
}

/// Initialize the adblock engine
#[no_mangle]
pub extern "system" fn Java_com_apex_browser_shields_AdblockEngine_init(
    env: JNIEnv,
    _class: JClass,
    context: JObject,
) -> jboolean {
    let mut engine_guard = ENGINE.lock().unwrap();
    match Engine::new() {
        Ok(engine) => {
            *engine_guard = Some(engine);
            jboolean::from(true)
        }
        Err(e) => {
            eprintln!("Failed to initialize adblock engine: {}", e);
            jboolean::from(false)
        }
    }
}

/// Compile filter rules from text
#[no_mangle]
pub extern "system" fn Java_com_apex_browser_shields_AdblockEngine_compileRules(
    env: JNIEnv,
    _class: JClass,
    rules: JString,
    callback: JObject,
) {
    let rules_str: String = env.get_string(&rules).unwrap().into();

    // Parse and compile rules in background
    std::thread::spawn(move || {
        let engine_guard = ENGINE.lock().unwrap();
        if let Some(engine) = engine_guard.as_ref() {
            // Create filter list from rules text
            let filter_list = FilterList::new(rules_str.as_bytes());
            match engine.compile_filters(filter_list) {
                Ok(compiled) => {
                    let compiled_arc = Arc::new(compiled);
                    let hash = format!("{:x}", md5::compute(&rules_str));

                    // Cache compiled rules
                    {
                        let mut cache = COMPILED_RULES.lock().unwrap();
                        cache.insert(hash.clone(), compiled_arc.clone());
                    }

                    // Call back to Java with compiled rules handle
                    let callback_class = env.get_object_class(&callback).unwrap();
                    let method = env.get_method_id(callback_class, "onCompiled", "(Ljava/lang/String;J)V").unwrap();
                    let hash_str = env.new_string(hash).unwrap();
                    env.call_method(&callback, method, &[hash_str.into(), (compiled_arc.as_ref() as *const _ as jlong).into()]).unwrap();
                }
                Err(e) => {
                    eprintln!("Failed to compile rules: {}", e);
                    let callback_class = env.get_object_class(&callback).unwrap();
                    let method = env.get_method_id(callback_class, "onCompiled", "(Ljava/lang/String;J)V").unwrap();
                    let hash_str = env.new_string("").unwrap();
                    env.call_method(&callback, method, &[hash_str.into(), 0i64.into()]).unwrap();
                }
            }
        }
    });
}

/// Set compiled rules on the engine
#[no_mangle]
pub extern "system" fn Java_com_apex_browser_shields_AdblockEngine_setRules(
    env: JNIEnv,
    _class: JClass,
    handle: jlong,
) -> jboolean {
    let compiled_ptr = handle as *const CompiledFilter;
    if compiled_ptr.is_null() {
        return jboolean::from(false);
    }

    // Safety: We trust the handle came from our compile function
    let compiled = unsafe { &*compiled_ptr };
    let mut engine_guard = ENGINE.lock().unwrap();
    if let Some(engine) = engine_guard.as_mut() {
        engine.set_compiled_filters(compiled.clone());
        jboolean::from(true)
    } else {
        jboolean::from(false)
    }
}

/// Check a URL against the compiled rules
#[no_mangle]
pub extern "system" fn Java_com_apex_browser_shields_AdblockEngine_checkUrl(
    env: JNIEnv,
    _class: JClass,
    url: JString,
    trigger_type: jint,
) -> jlong {
    let url_str: String = env.get_string(&url).unwrap().into();

    let engine_guard = ENGINE.lock().unwrap();
    if let Some(engine) = engine_guard.as_ref() {
        // Convert trigger type to adblock resource type
        let resource_type = match trigger_type {
            0 => adblock::ResourceType::Document,
            1 => adblock::ResourceType::Stylesheet,
            2 => adblock::ResourceType::Image,
            3 => adblock::ResourceType::Media,
            4 => adblock::ResourceType::Font,
            5 => adblock::ResourceType::Script,
            6 => adblock::ResourceType::XmlHttpRequest,
            7 => adblock::ResourceType::Fetch,
            8 => adblock::ResourceType::Ping,
            9 => adblock::ResourceType::CspReport,
            10 => adblock::ResourceType::WebSocket,
            11 => adblock::ResourceType::Other,
            _ => adblock::ResourceType::Other,
        };

        let request = adblock::Request::new(&url_str, resource_type);
        let match_result = engine.check_network_request(&request);

        let matched = match_result.matched;
        let rule_type = if matched {
            // Determine rule type from filter
            if match_result.filter.list_name.contains("privacy") || match_result.filter.list_name.contains("track") {
                RuleType::Tracker
            } else if match_result.filter.list_name.contains("ad") || match_result.filter.list_name.contains("banner") {
                RuleType::Ad
            } else if match_result.filter.list_name.contains("annoy") {
                RuleType::Annoyance
            } else {
                RuleType::None
            }
        } else {
            RuleType::None
        };

        // Check for HTTPS upgrade
        let https_upgrade = url_str.starts_with("http://") && !url_str.contains("localhost") && !url_str.contains("127.0.0.1");

        // Pack result into jlong (bit-packed)
        let result = ((matched as jlong) << 60) |
                     ((rule_type as jlong) << 56) |
                     ((https_upgrade as jlong) << 55);

        result
    } else {
        0
    }
}

/// Shutdown the engine
#[no_mangle]
pub extern "system" fn Java_com_apex_browser_shields_AdblockEngine_shutdown(
    _env: JNIEnv,
    _class: JClass,
) {
    let mut engine_guard = ENGINE.lock().unwrap();
    *engine_guard = None;
    let mut cache = COMPILED_RULES.lock().unwrap();
    cache.clear();
}

/// Update filter lists from bytes
#[no_mangle]
pub extern "system" fn Java_com_apex_browser_shields_AdblockEngine_updateFilterList(
    env: JNIEnv,
    _class: JClass,
    list_id: JString,
    data: JByteArray,
    callback: JObject,
) {
    let list_id_str: String = env.get_string(&list_id).unwrap().into();
    let data_bytes = env.convert_byte_array(&data).unwrap();

    let callback_class = env.get_object_class(&callback).unwrap();
    let method = env.get_method_id(callback_class, "onUpdateComplete", "(ZLjava/lang/String;)V").unwrap();

    std::thread::spawn(move || {
        let engine_guard = ENGINE.lock().unwrap();
        if let Some(engine) = engine_guard.as_ref() {
            let filter_list = FilterList::new(&data_bytes);
            match engine.compile_filters(filter_list) {
                Ok(compiled) => {
                    let compiled_arc = Arc::new(compiled);
                    let mut cache = COMPILED_RULES.lock().unwrap();
                    cache.insert(list_id_str.clone(), compiled_arc);

                    let success_str = env.new_string("OK").unwrap();
                    env.call_method(&callback, method, &[jboolean::from(true).into(), success_str.into()]).unwrap();
                }
                Err(e) => {
                    let error_str = env.new_string(&format!("{}", e)).unwrap();
                    env.call_method(&callback, method, &[jboolean::from(false).into(), error_str.into()]).unwrap();
                }
            }
        } else {
            let error_str = env.new_string("Engine not initialized").unwrap();
            env.call_method(&callback, method, &[jboolean::from(false).into(), error_str.into()]).unwrap();
        }
    });
}

/// Get statistics
#[no_mangle]
pub extern "system" fn Java_com_apex_browser_shields_AdblockEngine_getStats(
    env: JNIEnv,
    _class: JClass,
) -> JLongArray {
    let engine_guard = ENGINE.lock().unwrap();
    if let Some(engine) = engine_guard.as_ref() {
        let stats = engine.get_stats();
        let stats_array = env.new_long_array(4).unwrap();
        let values = [
            stats.total_filters as jlong,
            stats.compiled_filters as jlong,
            stats.memory_usage as jlong,
            0, // reserved
        ];
        env.set_long_array_region(&stats_array, 0, &values).unwrap();
        stats_array
    } else {
        env.new_long_array(4).unwrap()
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn test_rule_type_values() {
        assert_eq!(RuleType::None as i32, 0);
        assert_eq!(RuleType::Tracker as i32, 1);
        assert_eq!(RuleType::Ad as i32, 2);
        assert_eq!(RuleType::Annoyance as i32, 3);
        assert_eq!(RuleType::Malware as i32, 4);
        assert_eq!(RuleType::Social as i32, 5);
    }
}