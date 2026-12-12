use std::{
    ffi::{CStr, c_char, c_void},
    fs,
    path::Path,
    sync::OnceLock,
};
use tinyasr::{Event, Files, Models, Options, Session, Word};

const THREADS: usize = 4;
static MODELS: OnceLock<Models> = OnceLock::new();

type Callback = extern "C" fn(*mut c_void, *const u16, usize);

fn emit(callback: Callback, context: *mut c_void, text: &str) {
    let utf16: Vec<_> = text.encode_utf16().collect();
    callback(context, utf16.as_ptr(), utf16.len());
}

fn models(dir: &Path) -> Result<&'static Models, String> {
    if let Some(models) = MODELS.get() {
        return Ok(models);
    }
    let read = |name| fs::read(dir.join(name)).map_err(|err| format!("{name}: {err}"));
    let asr = read("en-ru-uk.tzf")?;
    let vad = read("silero_vad.onnx")?;
    let mut loaded = Models::load(Files {
        asr: &asr,
        vad: &vad,
    })?;
    if !loaded.langs().contains(&"ru") {
        return Err("В модели нет русского языка".into());
    }
    loaded.set_threads(THREADS);
    Ok(MODELS.get_or_init(|| loaded))
}

#[derive(Default)]
struct Transcript {
    committed: Vec<Word>,
    draft: Vec<Word>,
}

impl Transcript {
    fn apply(&mut self, event: Event) {
        match event {
            Event::Partial { mut open, tail } => {
                open.extend(tail);
                self.draft = open;
            }
            Event::Commit(words) => {
                self.committed.extend(words);
                self.draft.clear();
            }
            Event::Replace(words) => {
                self.committed = words;
                self.draft.clear();
            }
            Event::Language(_) | Event::Eou { .. } => {}
        }
    }
}

fn render<'a>(words: impl IntoIterator<Item = &'a Word>) -> String {
    let mut text = String::new();
    for word in words {
        if !word.join && !text.is_empty() {
            text.push(' ');
        }
        text.push_str(&word.text);
    }
    text
}

pub struct Recognition {
    session: Session<'static>,
    transcript: Transcript,
    previous: String,
}

/// # Safety
/// The caller provides a terminated model path and a callback valid until return.
#[unsafe(no_mangle)]
pub unsafe extern "C" fn recognition_prepare(
    dir: *const c_char,
    callback: Callback,
    context: *mut c_void,
) {
    let dir = unsafe { CStr::from_ptr(dir) };
    if let Err(error) = dir
        .to_str()
        .map_err(|err| err.to_string())
        .and_then(|dir| models(Path::new(dir)))
    {
        emit(callback, context, &error);
    }
}

#[unsafe(no_mangle)]
pub extern "C" fn recognition_open() -> *mut Recognition {
    let Some(models) = MODELS.get() else {
        return std::ptr::null_mut();
    };
    let session = Session::new(
        models,
        &["ru"],
        Options {
            start_lang: "ru".into(),
            beam: 4,
            ..Options::default()
        },
    );
    Box::into_raw(Box::new(Recognition {
        session,
        transcript: Transcript::default(),
        previous: String::new(),
    }))
}

/// # Safety
/// The caller has exclusive access to a live handle and valid audio and callback.
#[unsafe(no_mangle)]
pub unsafe extern "C" fn recognition_push(
    handle: *mut Recognition,
    audio: *const f32,
    count: usize,
    callback: Callback,
    context: *mut c_void,
) {
    let recognition = unsafe { &mut *handle };
    let audio = unsafe { std::slice::from_raw_parts(audio, count) };
    for event in recognition.session.push(audio) {
        recognition.transcript.apply(event);
    }
    let transcript = &recognition.transcript;
    let text = render(transcript.committed.iter().chain(&transcript.draft));
    if text != recognition.previous {
        emit(callback, context, &text);
        recognition.previous = text;
    }
}

/// # Safety
/// The caller has exclusive access to a live handle and a valid callback.
#[unsafe(no_mangle)]
pub unsafe extern "C" fn recognition_finish(
    handle: *mut Recognition,
    callback: Callback,
    context: *mut c_void,
) {
    let recognition = unsafe { &mut *handle };
    for event in recognition.session.finish() {
        recognition.transcript.apply(event);
    }
    emit(
        callback,
        context,
        &render(&recognition.transcript.committed),
    );
}

/// # Safety
/// The handle was returned by `recognition_open` and has not been freed.
#[unsafe(no_mangle)]
pub unsafe extern "C" fn recognition_close(handle: *mut Recognition) {
    drop(unsafe { Box::from_raw(handle) });
}

#[cfg(test)]
mod tests {
    use super::*;

    fn word(text: &str, join: bool) -> Word {
        Word {
            text: text.into(),
            start: 0.0,
            end: 0.0,
            join,
        }
    }

    #[test]
    fn partial_replaces_previous_hypothesis_and_preserves_latin() {
        let mut transcript = Transcript::default();
        transcript.apply(Event::Commit(vec![word("Проверь", false)]));
        transcript.apply(Event::Partial {
            open: vec![word("пол", false)],
            tail: vec![word("реквест", false)],
        });
        assert_eq!(
            render(transcript.committed.iter().chain(&transcript.draft)),
            "Проверь пол реквест"
        );
        transcript.apply(Event::Partial {
            open: vec![word("pull", false)],
            tail: vec![word("request", false)],
        });
        assert_eq!(
            render(transcript.committed.iter().chain(&transcript.draft)),
            "Проверь pull request"
        );
        transcript.apply(Event::Commit(vec![
            word("pull", false),
            word("request.", false),
        ]));
        assert!(transcript.draft.is_empty());
        assert_eq!(render(&transcript.committed), "Проверь pull request.");
    }

    #[test]
    fn replace_discards_commits_and_draft_for_this_transcript_only() {
        let mut transcript = Transcript::default();
        transcript.apply(Event::Commit(vec![word("Первый", false)]));
        transcript.apply(Event::Partial {
            open: vec![word("текст", false)],
            tail: Vec::new(),
        });
        transcript.apply(Event::Replace(vec![word("Java", false), word("!", true)]));
        assert!(transcript.draft.is_empty());
        assert_eq!(render(&transcript.committed), "Java!");
        let next = Transcript::default();
        assert_eq!(render(next.committed.iter().chain(&next.draft)), "");
    }
}
