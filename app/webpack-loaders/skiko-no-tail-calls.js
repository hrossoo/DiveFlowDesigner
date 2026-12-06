// Workaround for Safari 27.2 (iOS 27.2 and macOS 27.2), where the page stays blank.
//
// The graphics library (Skiko) reaches its compiled code through small wrapper functions that end
// in a "tail call". A bug in Safari 27.2's JavaScript engine (WebKit bug 329421) makes such calls
// pass NaN where a number 0 or 1 was meant, so everything is measured and drawn with broken sizes.
// Putting the call inside a try block means it is no longer a tail call, which avoids the bug.
//
// WebKit has fixed this in its own source; remove this loader once Safari versions with the bug
// are no longer in use.
module.exports = function (source) {
    let rewritten = 0;
    const out = source.replace(
        /^export let (\w+) = \(\.\.\.a\) => \((\w+) = loadedWasm\._\["(\w+)"\]\)\(\.\.\.a\)$/gm,
        (whole, name, same, target) => {
            rewritten++;
            return `export let ${name} = (...a) => { try { return (${same} = loadedWasm._["${target}"])(...a) } catch (e) { throw e } }`;
        },
    );
    if (rewritten === 0) throw new Error('Skiko wrappers were not found: the Safari 27.2 workaround needs updating for this Skiko version');
    if (/=> \(\w+ = loadedWasm\._\[/.test(out)) throw new Error('A Skiko tail-call wrapper was left in place: the Safari 27.2 workaround needs updating');
    return out;
};
