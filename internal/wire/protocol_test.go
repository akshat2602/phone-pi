package wire

import (
	"encoding/json"
	"testing"
)

func TestAttachmentLimits(t *testing.T) {
	for _, data := range [][]byte{nil, []byte("not an image"), make([]byte, 4<<20+1)} {
		r := Request{Version: Version, ID: 1, Op: Prompt, Text: "describe", Image: &Attachment{MimeType: "image/png", Data: data}}
		if r.Validate(false) == nil {
			t.Fatal("invalid image accepted")
		}
	}
}

func TestRequests(t *testing.T) {
	for _, test := range []struct {
		json         string
		local, phone bool
	}{
		{`{"version":1,"id":1,"op":"watch","session":"one"}`, true, true},
		{`{"version":1,"id":2,"op":"keys","data":"DQ=="}`, true, false},
		{`{"version":1,"id":3,"op":"resize","cols":80,"rows":24}`, true, false},
		{`{"version":1,"id":4,"op":"answer","dialog":"pending","text":"yes"}`, true, true},
		{`{"version":1,"id":5,"op":"answer","text":"yes"}`, false, false},
		{`{"version":1,"id":6,"op":"prompt","text":"  "}`, false, false},
		{`{"version":2,"id":7,"op":"list"}`, false, false},
		{`{"version":1,"op":"take"}`, false, false},
		{`{"version":1,"id":9,"op":"unknown"}`, false, false},
	} {
		var r Request
		if err := json.Unmarshal([]byte(test.json), &r); err != nil {
			t.Fatal(err)
		}
		if (r.Validate(true) == nil) != test.local || (r.Validate(false) == nil) != test.phone {
			t.Error(test.json)
		}
	}
}
