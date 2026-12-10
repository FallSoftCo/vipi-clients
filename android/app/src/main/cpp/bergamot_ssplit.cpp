#include "ssplit.h"

#include <cctype>
#include <cstdint>
#include <fstream>
#include <ostream>
#include <string>

namespace ug {
namespace ssplit {

namespace {

bool isAsciiSpace(unsigned char ch) {
    return ch == ' ' || ch == '\t' || ch == '\r' || ch == '\n' || ch == '\v' || ch == '\f';
}

bool isValidUtf8(const char* data, size_t size, size_t* errorOffset) {
    size_t i = 0;
    while (i < size) {
        const unsigned char b0 = static_cast<unsigned char>(data[i]);
        if (b0 <= 0x7F) {
            ++i;
            continue;
        }
        size_t len = 0;
        uint32_t cp = 0;
        uint32_t minCp = 0;
        if ((b0 & 0xE0) == 0xC0) {
            len = 2;
            cp = b0 & 0x1F;
            minCp = 0x80;
        } else if ((b0 & 0xF0) == 0xE0) {
            len = 3;
            cp = b0 & 0x0F;
            minCp = 0x800;
        } else if ((b0 & 0xF8) == 0xF0) {
            len = 4;
            cp = b0 & 0x07;
            minCp = 0x10000;
        } else {
            if (errorOffset)
                *errorOffset = i;
            return false;
        }
        if (i + len > size) {
            if (errorOffset)
                *errorOffset = i;
            return false;
        }
        for (size_t k = 1; k < len; ++k) {
            const unsigned char bk = static_cast<unsigned char>(data[i + k]);
            if ((bk & 0xC0) != 0x80) {
                if (errorOffset)
                    *errorOffset = i;
                return false;
            }
            cp = (cp << 6) | (bk & 0x3F);
        }
        if (cp < minCp || cp > 0x10FFFF || (cp >= 0xD800 && cp <= 0xDFFF)) {
            if (errorOffset)
                *errorOffset = i;
            return false;
        }
        i += len;
    }
    return true;
}

uint32_t decodeUtf8(const char* ptr, const char* end, size_t* bytesConsumed) {
    if (ptr >= end) {
        *bytesConsumed = 0;
        return 0;
    }
    const unsigned char b0 = static_cast<unsigned char>(ptr[0]);
    if (b0 <= 0x7F) {
        *bytesConsumed = 1;
        return b0;
    }
    if ((b0 & 0xE0) == 0xC0 && ptr + 2 <= end) {
        *bytesConsumed = 2;
        return ((b0 & 0x1F) << 6) | (static_cast<unsigned char>(ptr[1]) & 0x3F);
    }
    if ((b0 & 0xF0) == 0xE0 && ptr + 3 <= end) {
        *bytesConsumed = 3;
        return ((b0 & 0x0F) << 12) | ((static_cast<unsigned char>(ptr[1]) & 0x3F) << 6) |
               (static_cast<unsigned char>(ptr[2]) & 0x3F);
    }
    if ((b0 & 0xF8) == 0xF0 && ptr + 4 <= end) {
        *bytesConsumed = 4;
        return ((b0 & 0x07) << 18) | ((static_cast<unsigned char>(ptr[1]) & 0x3F) << 12) |
               ((static_cast<unsigned char>(ptr[2]) & 0x3F) << 6) |
               (static_cast<unsigned char>(ptr[3]) & 0x3F);
    }
    *bytesConsumed = 1;
    return b0;
}

bool isFullWidthSentenceEnd(uint32_t cp) {
    return cp == 0x3002 || cp == 0xFF01 || cp == 0xFF1F || cp == 0x0589 || cp == 0x0964 ||
           cp == 0x061F || cp == 0x06D4;
}

bool isAsciiSentenceEnd(uint32_t cp) { return cp == '.' || cp == '?' || cp == '!'; }

bool isClosingQuoteOrBracket(uint32_t cp) {
    return cp == '\'' || cp == '"' || cp == ')' || cp == ']' || cp == 0x2019 || cp == 0x201D ||
           cp == 0x00BB || cp == 0x300D || cp == 0x300F || cp == 0x3011 || cp == 0xFF09 ||
           cp == 0x300B;
}

bool isWhitespaceCodePoint(uint32_t cp) {
    return (cp <= 0x7F && isAsciiSpace(static_cast<unsigned char>(cp))) || cp == 0x00A0 ||
           cp == 0x2000 || cp == 0x2001 || cp == 0x2002 || cp == 0x2003 || cp == 0x3000;
}

string_view readLine(const char** start, const char* const stop) {
    string_view line;
    if (*start == stop) {
        return line;
    }
    const char* c = *start;
    while (c < stop && *c != '\n')
        ++c;
    const char* d = c;
    while (d > *start && *(d - 1) == '\r')
        --d;
    line = string_view(*start, static_cast<size_t>(d - *start));
    *start = (c == stop ? c : c + 1);
    return line;
}

string_view readParagraph(const char** start, const char* const stop) {
    string_view par;
    if (*start == stop) {
        return par;
    }
    const char* c = *start;
    const char* d = c;
    do {
        while (c < stop && *c != '\n')
            ++c;
        d = c;
        if (c < stop)
            ++c;
        while (d < stop && (*d == '\n' || *d == '\r'))
            ++d;
    } while (d < stop && d == c);

    const char* e = (c > *start && *(c - 1) == '\n') ? (c - 1) : c;
    while (e > *start && *(e - 1) == '\r')
        --e;
    par = string_view(*start, static_cast<size_t>(e - *start));
    *start = (d < stop ? d : stop);
    return par;
}

string_view trimView(string_view s) {
    size_t b = 0;
    size_t e = s.size();
    while (b < e && isAsciiSpace(static_cast<unsigned char>(s[b])))
        ++b;
    while (e > b && isAsciiSpace(static_cast<unsigned char>(s[e - 1])))
        --e;
    return string_view(s.data() + b, e - b);
}

} // namespace

SentenceSplitter::SentenceSplitter() = default;

SentenceSplitter::SentenceSplitter(std::string const& prefix_file) : SentenceSplitter() {
    if (!prefix_file.empty()) {
        load(prefix_file);
    }
}

void SentenceSplitter::load(std::string const& fname) {
    std::ifstream pfile(fname);
    std::string line;
    while (std::getline(pfile, line)) {
        declarePrefix(line);
    }
}

void SentenceSplitter::declarePrefix(string_view buffer) {
    const size_t hashPos = buffer.find('#');
    string_view token = trimView(hashPos == string_view::npos ? buffer : buffer.substr(0, hashPos));
    if (token.empty())
        return;
    bool numericOnly = false;
    if (hashPos != string_view::npos) {
        string_view rest = buffer.substr(hashPos);
        if (rest.find("NUMERIC_ONLY") != string_view::npos) {
            numericOnly = true;
        }
    }
    prefix_type_[std::string(token.data(), token.size())] = numericOnly ? 2 : 1;
}

void SentenceSplitter::loadFromSerialized(const string_view buffer) {
    const char* start = buffer.data();
    const char* stop = start + buffer.size();
    for (string_view line = readLine(&start, stop); line.data() != nullptr;
         line = readLine(&start, stop)) {
        declarePrefix(line);
    }
}

int SentenceSplitter::get_prefix_class(string_view piece) const {
    const size_t lastSpace = piece.find_last_of(" \t\r\n");
    if (lastSpace != string_view::npos) {
        piece = piece.substr(lastSpace + 1);
    }
    auto it = prefix_type_.find(piece);
    return it == prefix_type_.end() ? 0 : it->second;
}

string_view SentenceSplitter::operator()(string_view* rest) const {
    if (!rest || rest->empty()) {
        return string_view();
    }
    const char* begin = rest->data();
    const char* const end = begin + rest->size();

    // Skip leading whitespace while keeping pointer inside original buffer.
    while (begin < end) {
        size_t step = 0;
        const uint32_t cp = decodeUtf8(begin, end, &step);
        if (!isWhitespaceCodePoint(cp))
            break;
        begin += step;
    }
    if (begin >= end) {
        *rest = string_view();
        return string_view();
    }

    const char* cur = begin;
    while (cur < end) {
        size_t step = 0;
        const uint32_t cp = decodeUtf8(cur, end, &step);
        const bool fullWidth = isFullWidthSentenceEnd(cp);
        const bool asciiEnd = isAsciiSentenceEnd(cp);
        if (!fullWidth && !asciiEnd) {
            cur += step;
            continue;
        }

        const char* punctStart = cur;
        cur += step;
        while (cur < end) {
            size_t pStep = 0;
            const uint32_t pCp = decodeUtf8(cur, end, &pStep);
            if (!isAsciiSentenceEnd(pCp) && !isFullWidthSentenceEnd(pCp))
                break;
            cur += pStep;
        }
        const string_view punct(punctStart, static_cast<size_t>(cur - punctStart));

        // Consume optional closing quotes/brackets immediately after punctuation.
        const char* tailStart = cur;
        while (cur < end) {
            size_t tStep = 0;
            const uint32_t tCp = decodeUtf8(cur, end, &tStep);
            if (!isClosingQuoteOrBracket(tCp))
                break;
            cur += tStep;
        }
        const string_view tail(tailStart, static_cast<size_t>(cur - tailStart));

        // Measure whitespace after punctuation+tail.
        const char* wsStart = cur;
        while (cur < end) {
            size_t wStep = 0;
            const uint32_t wCp = decodeUtf8(cur, end, &wStep);
            if (!isWhitespaceCodePoint(wCp))
                break;
            cur += wStep;
        }
        const bool hasWsAfter = (cur > wsStart);

        // At end of paragraph, return the remainder up to wsStart.
        if (cur >= end) {
            *rest = string_view();
            return string_view(begin, static_cast<size_t>(wsStart - begin));
        }

        // ASCII punctuation requires whitespace after it (protects URLs, decimals, etc.).
        if (!fullWidth && !hasWsAfter) {
            continue;
        }

        // In-text ellipsis "[...]" should not split.
        if (punct == "..." && punctStart > begin && *(punctStart - 1) == '[' && tail == "]") {
            continue;
        }

        // Inspect next visible character after whitespace.
        size_t nextStep = 0;
        const uint32_t nextCp = decodeUtf8(cur, end, &nextStep);
        if (!fullWidth) {
            // Do not split if followed by an ASCII lowercase letter.
            if (nextCp >= 'a' && nextCp <= 'z') {
                continue;
            }
            if (punct == ".") {
                // Extract the word immediately preceding the period.
                const char* w = punctStart;
                while (w > begin && !isAsciiSpace(static_cast<unsigned char>(*(w - 1)))) {
                    --w;
                }
                const string_view prevWord(w, static_cast<size_t>(punctStart - w));
                const int prefixClass = get_prefix_class(prevWord);
                if (prefixClass == 1) {
                    continue;
                }
                if (prefixClass == 2 && nextCp >= '0' && nextCp <= '9') {
                    continue;
                }
                // Protect dotted abbreviations like "U.S." or "e.g." when single-letter token.
                if (prevWord.size() >= 2 && prevWord.find('.') != string_view::npos) {
                    continue;
                }
            }
        }

        *rest = string_view(cur, static_cast<size_t>(end - cur));
        return string_view(begin, static_cast<size_t>(wsStart - begin));
    }

    // No internal split found; trim trailing whitespace.
    const char* trimEnd = end;
    while (trimEnd > begin && isAsciiSpace(static_cast<unsigned char>(*(trimEnd - 1)))) {
        --trimEnd;
    }
    *rest = string_view();
    return string_view(begin, static_cast<size_t>(trimEnd - begin));
}

SentenceStream::SentenceStream(string_view text, SentenceSplitter const& splitter, splitmode mode,
                               bool verify_utf8)
    : SentenceStream(text.data(), text.size(), splitter, mode, verify_utf8) {}

SentenceStream::SentenceStream(char const* data, size_t datasize, SentenceSplitter const& splitter,
                               splitmode mode, bool verify_utf8)
    : cursor_(data), stop_(data + datasize), mode_(mode), splitter_(splitter), status_(0) {
    if (verify_utf8) {
        size_t errorOffset = 0;
        if (!isValidUtf8(data, datasize, &errorOffset)) {
            status_ = -1;
            error_message_ = "Invalid UTF-8 at byte offset " + std::to_string(errorOffset);
        }
    }
    if (mode == splitmode::one_paragraph_per_line) {
        paragraph_ = readLine(&cursor_, stop_);
    } else if (mode == splitmode::wrapped_text) {
        paragraph_ = readParagraph(&cursor_, stop_);
    }
}

int SentenceStream::status() const { return status_; }

std::string const& SentenceStream::error_message() const { return error_message_; }

bool SentenceStream::operator>>(string_view& snt) {
    if (!error_message_.empty())
        return false;
    if (paragraph_.empty() && cursor_ == stop_)
        return false;

    if (mode_ == splitmode::one_sentence_per_line) {
        snt = readLine(&cursor_, stop_);
    } else if (paragraph_.empty()) {
        snt = string_view();
        if (mode_ == splitmode::one_paragraph_per_line) {
            paragraph_ = readLine(&cursor_, stop_);
        } else {
            paragraph_ = readParagraph(&cursor_, stop_);
        }
    } else {
        snt = splitter_(&paragraph_);
    }
    return true;
}

bool SentenceStream::operator>>(std::string& snt) {
    string_view view;
    if (!((*this) >> view))
        return false;
    single_line(snt, view, "", false);
    return true;
}

std::ostream& single_line(std::ostream& out, string_view span, string_view end,
                          bool /*validate_utf*/) {
    std::string flattened;
    single_line(flattened, span, end, false);
    out.write(flattened.data(), static_cast<std::streamsize>(flattened.size()));
    return out;
}

std::string& single_line(std::string& snt, string_view span, string_view end,
                         bool /*validate_utf*/) {
    snt.clear();
    snt.reserve(span.size() + end.size());
    bool inLineBreak = false;
    for (size_t i = 0; i < span.size(); ++i) {
        const char ch = span[i];
        if (ch == '\r' || ch == '\n') {
            if (!inLineBreak) {
                snt.push_back(' ');
                inLineBreak = true;
            }
        } else {
            inLineBreak = false;
            snt.push_back(ch);
        }
    }
    snt.append(end.data(), end.size());
    return snt;
}

} // namespace ssplit
} // namespace ug
